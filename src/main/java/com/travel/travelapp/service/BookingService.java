package com.travel.travelapp.service;

import com.travel.travelapp.dto.BookingHistoryResponse;
import com.travel.travelapp.dto.BookingPageResponse;
import com.travel.travelapp.dto.BookingResponse;
import com.travel.travelapp.dto.CreateBookingRequest;
import com.travel.travelapp.dto.GuestBookingRequest;
import com.travel.travelapp.dto.GuestLockResponse;
import com.travel.travelapp.dto.PassengerRequest;
import com.travel.travelapp.dto.RefundQuoteResponse;
import com.travel.travelapp.dto.PaymentCheckoutResponse;
import com.travel.travelapp.dto.SeatAvailabilityResponse;
import com.travel.travelapp.dto.StopResponse;
import com.travel.travelapp.dto.VerifyPaymentRequest;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.Booking;
import com.travel.travelapp.entity.BookingSeat;
import com.travel.travelapp.entity.BookingStatus;
import com.travel.travelapp.entity.PaymentGateway;
import com.travel.travelapp.entity.Seat;
import com.travel.travelapp.entity.PaymentMode;
import com.travel.travelapp.entity.PaymentStatus;
import com.travel.travelapp.entity.RouteReview;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.exception.BadRequestException;
import com.travel.travelapp.exception.BookingClosedException;
import com.travel.travelapp.exception.ResourceNotFoundException;
import com.travel.travelapp.exception.SeatAlreadyBookedException;
import com.travel.travelapp.repository.BookingRepository;
import com.travel.travelapp.repository.BookingSeatRepository;
import com.travel.travelapp.repository.SeatRepository;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.RouteReviewRepository;
import com.travel.travelapp.repository.UserRepository;
import com.travel.travelapp.util.PhoneNumbers;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BookingService {

    private static final String SEAT_CONFLICT_MESSAGE = "Seat already booked for this schedule";
    private static final String ONLINE_PAYMENT_LOCK_MESSAGE = "ONLINE payments must use seat lock and payment checkout";
    static final String INVALID_PHONE_MESSAGE = "Enter a valid 10-digit Indian mobile number";
    // Same answer for a missing booking, someone else's booking and a wrong token: no hints.
    private static final String GUEST_LOCK_NOT_FOUND_MESSAGE = "Booking not found";
    private static final List<BookingStatus> ACTIVE_SEAT_BLOCKING_STATUSES = List.of(
            BookingStatus.BOOKED, BookingStatus.CONFIRMED, BookingStatus.LOCKED);

    private final TripScheduleRepository tripScheduleRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final SeatRepository seatRepository;
    private final UserRepository userRepository;
    private final RouteReviewRepository routeReviewRepository;
    private final BookingCutoffPolicy bookingCutoff;
    private final PnrGenerator pnrGenerator;
    private final CancellationService cancellationService;
    private final ScheduleStopService scheduleStopService;

    @Value("${app.booking.lock-minutes:5}")
    private long seatLockMinutes;

    // Bookings stay open for this many calendar days (including today). Default: 7.
    @Value("${app.booking.window-days:7}")
    private int bookingWindowDays;

    @Value("${app.payment.gateway:MOCK}")
    private PaymentGateway configuredPaymentGateway;

    @Transactional
    public SeatAvailabilityResponse getSeatAvailability(Long tripScheduleId) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        TripSchedule schedule = tripScheduleRepository.findById(tripScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found"));

        int totalSeats = schedule.getBus().getTotalSeats();
        List<Booking> activeBookings = bookingRepository.findByTripScheduleIdAndBookingStatusIn(
                tripScheduleId, ACTIVE_SEAT_BLOCKING_STATUSES);

        Set<Integer> bookedSeats = new HashSet<>();
        Set<Integer> lockedSeats = new HashSet<>();

        for (Booking booking : activeBookings) {
            if (booking.getBookingStatus().isBookedState()) {
                bookedSeats.addAll(extractActiveSeatNumbers(booking));
                continue;
            }

            if (booking.getBookingStatus() == BookingStatus.LOCKED
                    && booking.getLockExpiresAt() != null
                    && booking.getLockExpiresAt().isAfter(now)) {
                lockedSeats.addAll(extractActiveSeatNumbers(booking));
            }
        }

        lockedSeats.removeAll(bookedSeats);

        List<Integer> availableSeats = new ArrayList<>();
        for (int seat = 1; seat <= totalSeats; seat++) {
            if (!bookedSeats.contains(seat) && !lockedSeats.contains(seat)) {
                availableSeats.add(seat);
            }
        }

        return SeatAvailabilityResponse.builder()
                .tripScheduleId(tripScheduleId)
                .totalSeats(totalSeats)
                .bookedSeats(bookedSeats.stream().sorted().toList())
                .lockedSeats(lockedSeats.stream().sorted().toList())
                .availableSeats(availableSeats)
                .bookingOpen(bookingCutoff.isOpen(schedule))
                .bookingClosesAt(bookingCutoff.closesAt(schedule))
                .build();
    }

    @Transactional
    public BookingResponse createSeatLock(CreateBookingRequest request, String userEmail) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking lockBooking = newBookingForSeats(
                request.getTripScheduleId(), request.getSeatNumber(), request.getSeatNumbers(),
                request.getPassengers(), request.getBoardingStopId(), request.getDroppingStopId(), now);
        lockBooking.setBookedByUser(requireUser(userEmail));
        lockBooking.setPassengerName(request.getPassengerName().trim());
        lockBooking.setPassengerPhone(request.getPassengerPhone().trim());
        lockBooking.setPaymentMode(request.getPaymentMode());
        lockBooking.setPaymentGateway(request.getPaymentMode() == PaymentMode.ONLINE ? configuredPaymentGateway : null);
        markLocked(lockBooking, now);

        Booking saved = bookingRepository.save(lockBooking);
        return toBookingResponse(saved);
    }

    /**
     * Guest checkout, step 1: hold the seats for a customer without an account. Same schedule
     * row lock and seat checks as a signed-in lock (newBookingForSeats); the returned token
     * stands in for the login on the next steps.
     */
    @Transactional
    public GuestLockResponse createGuestSeatLock(GuestBookingRequest request) {
        String phone = PhoneNumbers.normalizeIndianMobile(request.getContactPhone())
                .orElseThrow(() -> new BadRequestException(INVALID_PHONE_MESSAGE));

        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking lockBooking = newBookingForSeats(
                request.getTripScheduleId(), null, request.getSeatNumbers(), request.getPassengers(),
                request.getBoardingStopId(), request.getDroppingStopId(), now);
        String guestToken = GuestBookingTokens.newToken();
        lockBooking.setBookedByUser(null);
        lockBooking.setGuestTokenHash(GuestBookingTokens.hash(guestToken));
        lockBooking.setPassengerName(request.getPassengers().get(0).getName().trim());
        lockBooking.setPassengerPhone(phone);
        lockBooking.setContactEmail(normalizeEmail(request.getContactEmail()));
        lockBooking.setPaymentMode(PaymentMode.ONLINE);
        lockBooking.setPaymentGateway(configuredPaymentGateway);
        markLocked(lockBooking, now);

        Booking saved = bookingRepository.save(lockBooking);
        return new GuestLockResponse(toBookingResponse(saved), guestToken);
    }

    @Transactional(noRollbackFor = BookingClosedException.class)
    public BookingResponse confirmSeatLock(Long lockBookingId, String userEmail, boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = bookingRepository.findDetailedById(lockBookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (booking.getBookingStatus() != BookingStatus.LOCKED) {
            throw new BadRequestException("Booking is not in locked state");
        }

        if (!isAdmin && !booking.isOwnedBy(userEmail)) {
            throw new AccessDeniedException("You are not allowed to confirm this booking lock");
        }

        if (booking.getLockExpiresAt() == null || !booking.getLockExpiresAt().isAfter(now)) {
            releaseLockInternal(booking);
            throw new BadRequestException("Seat lock expired. Please lock seats again");
        }

        TripSchedule schedule = tripScheduleRepository.findByIdForUpdate(booking.getTripSchedule().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found"));
        ensureOpenOrReleaseLock(booking, schedule);

        if (booking.getPaymentMode() == PaymentMode.ONLINE && booking.getPaymentStatus() != PaymentStatus.PAID) {
            throw new BadRequestException("Online payment is still pending for this seat lock");
        }

        return finalizeLockedBooking(booking);
    }

    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request, String userEmail) {
        if (request.getPaymentMode() == PaymentMode.ONLINE) {
            throw new BadRequestException(ONLINE_PAYMENT_LOCK_MESSAGE);
        }

        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = newBookingForSeats(
                request.getTripScheduleId(), request.getSeatNumber(), request.getSeatNumbers(),
                request.getPassengers(), request.getBoardingStopId(), request.getDroppingStopId(), now);
        booking.setBookedByUser(requireUser(userEmail));
        booking.setPassengerName(request.getPassengerName().trim());
        booking.setPassengerPhone(request.getPassengerPhone().trim());
        booking.setPaymentMode(request.getPaymentMode());
        booking.setBookingStatus(BookingStatus.BOOKED);
        booking.setLockExpiresAt(null);
        assignPnr(booking);

        Booking saved = bookingRepository.save(booking);
        return toBookingResponse(saved);
    }

    @Transactional(noRollbackFor = BookingClosedException.class)
    public PaymentCheckoutResponse createPaymentCheckout(Long bookingId, String userEmail, boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = loadAccessibleBooking(bookingId, userEmail, isAdmin);
        return startCheckout(booking, now);
    }

    /** Guest checkout, step 2. */
    @Transactional(noRollbackFor = BookingClosedException.class)
    public PaymentCheckoutResponse createGuestPaymentCheckout(Long bookingId, String guestToken) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);
        return startCheckout(loadGuestLock(bookingId, guestToken), now);
    }

    private PaymentCheckoutResponse startCheckout(Booking booking, LocalDateTime now) {
        ensureLockIsActiveForPayment(booking, now);
        ensureOpenOrReleaseLock(booking, booking.getTripSchedule());
        if (booking.getPaymentMode() != PaymentMode.ONLINE) {
            throw new BadRequestException("Checkout is only available for ONLINE payments");
        }

        booking.setPaymentStatus(PaymentStatus.PENDING);
        booking.setPaymentGateway(booking.getPaymentGateway() == null ? configuredPaymentGateway : booking.getPaymentGateway());
        if (booking.getPaymentSessionId() == null || booking.getPaymentSessionId().isBlank()) {
            booking.setPaymentSessionId("pay_" + UUID.randomUUID().toString().replace("-", ""));
        }

        Booking saved = bookingRepository.save(booking);
        return PaymentCheckoutResponse.builder()
                .bookingId(saved.getId())
                .paymentGateway(saved.getPaymentGateway())
                .paymentStatus(saved.getPaymentStatus())
                .paymentSessionId(saved.getPaymentSessionId())
                .amount(saved.getAmount())
                .payableUntil(saved.getLockExpiresAt())
                .build();
    }

    @Transactional
    public BookingResponse verifyPayment(
            Long bookingId,
            VerifyPaymentRequest request,
            String userEmail,
            boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = loadAccessibleBooking(bookingId, userEmail, isAdmin);
        return completePayment(booking, request, now);
    }

    /** Guest checkout, step 3: the payment is verified and the booking confirmed. */
    @Transactional
    public BookingResponse verifyGuestPayment(Long bookingId, VerifyPaymentRequest request, String guestToken) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);
        return completePayment(loadGuestLock(bookingId, guestToken), request, now);
    }

    private BookingResponse completePayment(Booking booking, VerifyPaymentRequest request, LocalDateTime now) {
        // No departure cutoff here: a lock taken before the cutoff that is still unexpired has
        // already been paid for at the gateway, so it must be confirmed, not refused.
        ensureLockIsActiveForPayment(booking, now);
        if (booking.getPaymentMode() != PaymentMode.ONLINE) {
            throw new BadRequestException("Only ONLINE bookings can be verified through payment checkout");
        }
        if (booking.getPaymentSessionId() == null || !booking.getPaymentSessionId().equals(request.getPaymentSessionId())) {
            throw new BadRequestException("Invalid payment session for this booking lock");
        }

        booking.setPaymentStatus(PaymentStatus.PAID);
        booking.setPaymentGateway(booking.getPaymentGateway() == null ? configuredPaymentGateway : booking.getPaymentGateway());
        booking.setPaymentReference(request.getPaymentId().trim());
        booking.setPaidAt(now);
        return finalizeLockedBooking(booking);
    }

    @Transactional
    public BookingResponse getBookingById(Long bookingId, String userEmail, boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));

        if (!isAdmin && !booking.isOwnedBy(userEmail)) {
            throw new AccessDeniedException("You are not allowed to view this booking");
        }
        if (booking.getBookingStatus() == BookingStatus.LOCKED
                && (booking.getLockExpiresAt() == null || !booking.getLockExpiresAt().isAfter(now))) {
            releaseLockInternal(booking);
            throw new ResourceNotFoundException("Booking not found");
        }
        return toBookingResponse(booking);
    }

    @Transactional
    public void releaseSeatLock(Long bookingId, String userEmail, boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (booking.getBookingStatus() != BookingStatus.LOCKED) {
            throw new BadRequestException("Only locked bookings can be released");
        }
        if (!isAdmin && !booking.isOwnedBy(userEmail)) {
            throw new AccessDeniedException("You are not allowed to release this booking lock");
        }
        releaseLockInternal(booking);
    }

    /** A guest gives the held seats back (for example on leaving the payment step). */
    @Transactional
    public void releaseGuestSeatLock(Long bookingId, String guestToken) {
        purgeExpiredLocks(LocalDateTime.now());
        Booking booking = loadGuestLock(bookingId, guestToken);
        if (booking.getBookingStatus() != BookingStatus.LOCKED) {
            throw new BadRequestException("Only locked bookings can be released");
        }
        releaseLockInternal(booking);
    }

    /** What cancelling this booking now would refund; the owner or an admin may ask. */
    @Transactional(readOnly = true)
    public RefundQuoteResponse quoteCancellation(Long bookingId, String userEmail, boolean isAdmin) {
        Booking booking = loadAccessibleBooking(bookingId, userEmail, isAdmin);
        return cancellationService.quoteResponse(booking, isAdmin);
    }

    @Transactional
    public void cancelBooking(Long bookingId, String userEmail, boolean isAdmin) {
        LocalDateTime now = LocalDateTime.now();
        purgeExpiredLocks(now);

        Booking booking = loadAccessibleBooking(bookingId, userEmail, isAdmin);
        AppUser cancelledBy = requireUser(userEmail);

        if (booking.getBookingStatus() == BookingStatus.LOCKED) {
            // An unpaid seat hold: nothing to refund, just give the seats back.
            releaseLockInternal(booking);
            return;
        }

        // Refund slab, departure check, schedule row lock: CancellationService.
        cancellationService.cancel(booking, cancelledBy, isAdmin);
    }

    @Transactional
    public List<BookingHistoryResponse> getMyBookings(String userEmail) {
        purgeExpiredLocks(LocalDateTime.now());
        userRepository.findByEmailIgnoreCase(userEmail).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        List<Booking> bookings = bookingRepository
                .findByBookedByUserEmailIgnoreCaseAndBookingStatusNotOrderByBookedAtDesc(userEmail, BookingStatus.LOCKED);
        return toHistoryResponses(bookings);
    }

    @Transactional
    public List<BookingHistoryResponse> getAllBookingsForAdmin() {
        purgeExpiredLocks(LocalDateTime.now());
        return toHistoryResponses(bookingRepository.findByBookingStatusNotOrderByBookedAtDesc(BookingStatus.LOCKED));
    }

    @Transactional
    public BookingPageResponse getMyBookingsPaged(String userEmail, BookingStatus status, int page, int size) {
        purgeExpiredLocks(LocalDateTime.now());
        userRepository.findByEmailIgnoreCase(userEmail).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        BookingStatus normalizedStatus = BookingStatus.normalizeFilter(status);
        if (normalizedStatus == BookingStatus.LOCKED) {
            throw new BadRequestException("LOCKED status is transient and not available for history");
        }

        PageRequest pageRequest = PageRequest.of(page, size);
        Page<Booking> bookingsPage = normalizedStatus == null
                ? bookingRepository.findByBookedByUserEmailIgnoreCaseAndBookingStatusNotOrderByBookedAtDesc(
                        userEmail, BookingStatus.LOCKED, pageRequest)
                : bookingRepository.findByBookedByUserEmailIgnoreCaseAndBookingStatusOrderByBookedAtDesc(
                        userEmail, normalizedStatus, pageRequest);
        return toPageResponse(bookingsPage, page, size);
    }

    @Transactional
    public BookingPageResponse getAllBookingsForAdminPaged(BookingStatus status, int page, int size) {
        purgeExpiredLocks(LocalDateTime.now());
        BookingStatus normalizedStatus = BookingStatus.normalizeFilter(status);
        if (normalizedStatus == BookingStatus.LOCKED) {
            throw new BadRequestException("LOCKED status is transient and not available for history");
        }

        PageRequest pageRequest = PageRequest.of(page, size);
        Page<Booking> bookingsPage = normalizedStatus == null
                ? bookingRepository.findByBookingStatusNotOrderByBookedAtDesc(BookingStatus.LOCKED, pageRequest)
                : bookingRepository.findByBookingStatusOrderByBookedAtDesc(normalizedStatus, pageRequest);
        return toPageResponse(bookingsPage, page, size);
    }

    @Transactional
    public int cleanupExpiredLocks() {
        return purgeExpiredLocks(LocalDateTime.now());
    }

    private int purgeExpiredLocks(LocalDateTime now) {
        List<Booking> expiredLocks = bookingRepository.findByBookingStatusAndLockExpiresAtBefore(
                BookingStatus.LOCKED, now.plusNanos(1));
        if (expiredLocks.isEmpty()) {
            return 0;
        }

        List<Long> expiredLockIds = expiredLocks.stream().map(Booking::getId).toList();
        bookingSeatRepository.deleteByBookingIdIn(expiredLockIds);
        bookingRepository.deleteAllByIdInBatch(expiredLockIds);
        return expiredLockIds.size();
    }

    private Booking loadAccessibleBooking(Long bookingId, String userEmail, boolean isAdmin) {
        Booking booking = bookingRepository.findDetailedById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        if (!isAdmin && !booking.isOwnedBy(userEmail)) {
            throw new AccessDeniedException("You are not allowed to access this booking");
        }
        return booking;
    }

    /**
     * The guest's own seat lock. The token is checked against the stored hash; it is cleared when
     * the booking is confirmed, so after that the token opens nothing (PNR + phone is used instead).
     */
    private Booking loadGuestLock(Long bookingId, String guestToken) {
        Booking booking = bookingRepository.findDetailedById(bookingId).orElse(null);
        if (booking == null
                || !booking.isGuestBooking()
                || !GuestBookingTokens.matches(guestToken, booking.getGuestTokenHash())) {
            throw new ResourceNotFoundException(GUEST_LOCK_NOT_FOUND_MESSAGE);
        }
        return booking;
    }

    /**
     * Every path that sells seats starts here: it takes the PESSIMISTIC_WRITE lock on the
     * trip_schedules row (so all lock/book requests for one trip run one at a time), checks the
     * trip is still bookable and the seats are free, and returns an unsaved booking holding them.
     * The caller fills in who is booking and the status, then saves inside the same transaction.
     */
    private Booking newBookingForSeats(
            Long tripScheduleId,
            Integer seatNumber,
            List<Integer> seatNumbers,
            List<PassengerRequest> passengers,
            Long boardingStopId,
            Long droppingStopId,
            LocalDateTime now) {
        TripSchedule schedule = tripScheduleRepository.findByIdForUpdate(tripScheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found"));
        ensureBookable(schedule);
        // Checked before the seats: the stops must belong to this trip and have the right type.
        ScheduleStopService.ChosenStops stops =
                scheduleStopService.resolveChosenStops(schedule, boardingStopId, droppingStopId);

        List<Integer> requestedSeatNumbers = validateSeatNumbers(
                normalizeSeatNumbers(seatNumber, seatNumbers),
                schedule.getBus().getTotalSeats());
        ensurePassengerPerSeat(passengers, requestedSeatNumbers.size());
        Map<Integer, Seat> seatByNumber = loadScheduleSeats(schedule, requestedSeatNumbers);
        ensureSeatsAreAvailable(schedule.getId(), requestedSeatNumbers, now, null);

        Booking booking = new Booking();
        booking.setTripSchedule(schedule);
        booking.setBoardingStop(stops.boarding());
        booking.setDroppingStop(stops.dropping());
        booking.setPaymentStatus(PaymentStatus.PENDING);
        booking.setAmount(calculateAmount(schedule.getBaseFare(), requestedSeatNumbers.size()));
        booking.setBookedAt(now);
        booking.setBookingSeats(buildBookingSeats(booking, requestedSeatNumbers, seatByNumber, passengers));
        return booking;
    }

    /** A booking gets its PNR when it is confirmed (paid online or pay-on-board), never while locked. */
    private void assignPnr(Booking booking) {
        if (booking.getPnr() == null) {
            booking.setPnr(pnrGenerator.generateUnique(bookingRepository::existsByPnr));
        }
    }

    private void markLocked(Booking booking, LocalDateTime now) {
        booking.setBookingStatus(BookingStatus.LOCKED);
        booking.setLockExpiresAt(now.plusMinutes(seatLockMinutes));
    }

    /** Passenger details are optional for signed-in customers, but when sent there is one per seat. */
    private void ensurePassengerPerSeat(List<PassengerRequest> passengers, int seatCount) {
        if (passengers != null && !passengers.isEmpty() && passengers.size() != seatCount) {
            throw new BadRequestException("Add one passenger for each selected seat");
        }
    }

    private static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    // Enforce the booking horizon and the departure cutoff server-side, so the API can't be used
    // to book a trip that search hides (outside the window, or departed / about to depart).
    private void ensureBookable(TripSchedule schedule) {
        ensureWithinBookingWindow(schedule, bookingCutoff.now());
        bookingCutoff.ensureOpen(schedule);
    }

    /** Past the cutoff, a held seat is given back before refusing (callers don't roll this back). */
    private void ensureOpenOrReleaseLock(Booking booking, TripSchedule schedule) {
        if (!bookingCutoff.isOpen(schedule)) {
            releaseLockInternal(booking);
            bookingCutoff.ensureOpen(schedule);
        }
    }

    private void ensureWithinBookingWindow(TripSchedule schedule, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate travelDate = schedule.getTravelDate();
        int windowDays = Math.max(bookingWindowDays, 1);
        LocalDate maxDate = today.plusDays(windowDays - 1L);
        if (travelDate.isBefore(today) || travelDate.isAfter(maxDate)) {
            throw new BadRequestException(
                    "Bookings are open only for the next " + windowDays + " days");
        }
    }

    private void ensureLockIsActiveForPayment(Booking booking, LocalDateTime now) {
        if (booking.getBookingStatus() != BookingStatus.LOCKED) {
            throw new BadRequestException("Booking is not in locked state");
        }
        if (booking.getLockExpiresAt() == null || !booking.getLockExpiresAt().isAfter(now)) {
            releaseLockInternal(booking);
            throw new BadRequestException("Seat lock expired. Please lock seats again");
        }
    }

    private AppUser requireUser(String userEmail) {
        return userRepository.findByEmailIgnoreCase(userEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private List<Integer> normalizeSeatNumbers(Integer seatNumber, List<Integer> seatNumbers) {
        LinkedHashSet<Integer> uniqueSeats = new LinkedHashSet<>();
        if (seatNumbers != null) {
            for (Integer seat : seatNumbers) {
                if (seat != null) {
                    uniqueSeats.add(seat);
                }
            }
        }
        if (seatNumber != null) {
            uniqueSeats.add(seatNumber);
        }

        if (uniqueSeats.isEmpty()) {
            throw new BadRequestException("At least one seat number is required");
        }
        return new ArrayList<>(uniqueSeats);
    }

    private List<Integer> validateSeatNumbers(List<Integer> seatNumbers, int totalSeats) {
        for (Integer seatNumber : seatNumbers) {
            if (seatNumber == null || seatNumber < 1) {
                throw new BadRequestException("Seat number must be at least 1");
            }
            if (seatNumber > totalSeats) {
                throw new BadRequestException("Seat number exceeds bus capacity");
            }
        }
        return seatNumbers;
    }

    private Map<Integer, Seat> loadScheduleSeats(TripSchedule schedule, List<Integer> requestedSeatNumbers) {
        List<Seat> seats = seatRepository.findByBusIdAndSeatNumberInAndActiveTrueOrderBySeatNumberAsc(
                schedule.getBus().getId(), requestedSeatNumbers);
        if (seats.size() < requestedSeatNumbers.size()) {
            ensureSeatInventoryForBus(schedule);
            seats = seatRepository.findByBusIdAndSeatNumberInAndActiveTrueOrderBySeatNumberAsc(
                    schedule.getBus().getId(), requestedSeatNumbers);
        }
        Map<Integer, Seat> seatByNumber = new HashMap<>();
        for (Seat seat : seats) {
            seatByNumber.put(seat.getSeatNumber(), seat);
        }

        List<Integer> missingSeats = requestedSeatNumbers.stream()
                .filter(seatNumber -> !seatByNumber.containsKey(seatNumber))
                .sorted()
                .toList();
        if (!missingSeats.isEmpty()) {
            throw new BadRequestException("Seat not available on this bus: " + missingSeats);
        }
        return seatByNumber;
    }

    private void ensureSeatInventoryForBus(TripSchedule schedule) {
        Long busId = schedule.getBus().getId();
        int totalSeats = schedule.getBus().getTotalSeats();
        List<Seat> currentSeats = seatRepository.findByBusIdOrderBySeatNumberAsc(busId);
        Map<Integer, Seat> seatByNumber = new HashMap<>();
        for (Seat seat : currentSeats) {
            seatByNumber.put(seat.getSeatNumber(), seat);
        }

        for (int seatNumber = 1; seatNumber <= totalSeats; seatNumber++) {
            Seat seat = seatByNumber.get(seatNumber);
            if (seat == null) {
                Seat newSeat = new Seat();
                newSeat.setBus(schedule.getBus());
                newSeat.setSeatNumber(seatNumber);
                newSeat.setActive(true);
                seatRepository.save(newSeat);
            } else if (!Boolean.TRUE.equals(seat.getActive())) {
                seat.setActive(true);
                seatRepository.save(seat);
            }
        }
    }

    private void ensureSeatsAreAvailable(
            Long tripScheduleId, List<Integer> requestedSeatNumbers, LocalDateTime now, Long ignoredBookingId) {
        Set<Integer> requestedSet = new HashSet<>(requestedSeatNumbers);
        List<Booking> activeBookings = bookingRepository.findByTripScheduleIdAndBookingStatusIn(
                tripScheduleId, ACTIVE_SEAT_BLOCKING_STATUSES);

        for (Booking booking : activeBookings) {
            if (ignoredBookingId != null && ignoredBookingId.equals(booking.getId())) {
                continue;
            }
            if (booking.getBookingStatus() == BookingStatus.LOCKED
                    && (booking.getLockExpiresAt() == null || !booking.getLockExpiresAt().isAfter(now))) {
                continue;
            }

            for (Integer seatNumber : extractActiveSeatNumbers(booking)) {
                if (requestedSet.contains(seatNumber)) {
                    throw new SeatAlreadyBookedException(SEAT_CONFLICT_MESSAGE);
                }
            }
        }
    }

    /** One row per seat, in ascending seat order; passenger i (if given) sits in the i-th seat. */
    private List<BookingSeat> buildBookingSeats(
            Booking booking,
            List<Integer> requestedSeatNumbers,
            Map<Integer, Seat> seatByNumber,
            List<PassengerRequest> passengers) {
        List<Integer> sortedSeats = requestedSeatNumbers.stream().sorted().toList();
        List<BookingSeat> bookingSeats = new ArrayList<>();
        for (int i = 0; i < sortedSeats.size(); i++) {
            BookingSeat bookingSeat = new BookingSeat();
            bookingSeat.setBooking(booking);
            bookingSeat.setSeat(seatByNumber.get(sortedSeats.get(i)));
            bookingSeat.setActive(true);
            if (passengers != null && i < passengers.size()) {
                PassengerRequest passenger = passengers.get(i);
                bookingSeat.setPassengerName(passenger.getName().trim());
                bookingSeat.setPassengerAge(passenger.getAge());
                bookingSeat.setPassengerGender(passenger.getGender());
            }
            bookingSeats.add(bookingSeat);
        }
        return bookingSeats;
    }

    private BigDecimal calculateAmount(BigDecimal baseFare, int seatsCount) {
        return baseFare.multiply(BigDecimal.valueOf(seatsCount));
    }

    private BookingResponse finalizeLockedBooking(Booking booking) {
        booking.setBookingStatus(BookingStatus.BOOKED);
        booking.setLockExpiresAt(null);
        booking.setGuestTokenHash(null); // the guest token only ever opens an unconfirmed lock
        assignPnr(booking);
        Booking saved = bookingRepository.save(booking);
        return toBookingResponse(saved);
    }

    private void releaseLockInternal(Booking booking) {
        bookingSeatRepository.deleteByBookingId(booking.getId());
        bookingRepository.deleteById(booking.getId());
    }

    private BookingPageResponse toPageResponse(Page<Booking> bookingsPage, int page, int size) {
        return BookingPageResponse.builder()
                .items(toHistoryResponses(bookingsPage.getContent()))
                .page(page)
                .size(size)
                .totalElements(bookingsPage.getTotalElements())
                .totalPages(bookingsPage.getTotalPages())
                .first(bookingsPage.isFirst())
                .last(bookingsPage.isLast())
                .build();
    }

    private List<BookingHistoryResponse> toHistoryResponses(List<Booking> bookings) {
        Map<Long, RouteReview> reviewByBookingId = routeReviewRepository.findByBookingIdIn(
                        bookings.stream().map(Booking::getId).toList())
                .stream()
                .collect(java.util.stream.Collectors.toMap(review -> review.getBooking().getId(), review -> review));
        return bookings.stream()
                .map(booking -> toHistoryResponse(booking, reviewByBookingId.get(booking.getId())))
                .toList();
    }

    private BookingResponse toBookingResponse(Booking booking) {
        List<Integer> seatNumbers = extractActiveSeatNumbers(booking);
        return BookingResponse.builder()
                .bookingId(booking.getId())
                .pnr(booking.getPnr())
                .refundAmount(booking.getRefundAmount())
                .refundPercent(booking.getRefundPercent())
                .refundSlabMinHours(booking.getRefundSlabMinHours())
                .boardingStop(StopResponse.of(booking.getBoardingStop()))
                .droppingStop(StopResponse.of(booking.getDroppingStop()))
                .tripScheduleId(booking.getTripSchedule().getId())
                .travelDate(booking.getTripSchedule().getTravelDate())
                .departureTime(booking.getTripSchedule().getDepartureTime())
                .arrivalTime(booking.getTripSchedule().getArrivalTime())
                .source(booking.getTripSchedule().getRoute().getSource())
                .destination(booking.getTripSchedule().getRoute().getDestination())
                .busNumber(booking.getTripSchedule().getBus().getBusNumber())
                .busType(booking.getTripSchedule().getBus().getBusType().name())
                .boardingPoint(booking.getTripSchedule().getBoardingPoint())
                .boardingNotes(booking.getTripSchedule().getBoardingNotes())
                .droppingPoint(booking.getTripSchedule().getDroppingPoint())
                .droppingNotes(booking.getTripSchedule().getDroppingNotes())
                .seatNumbers(seatNumbers)
                .seatNumber(seatNumbers.isEmpty() ? null : seatNumbers.get(0))
                .passengerName(booking.getPassengerName())
                .passengerPhone(booking.getPassengerPhone())
                .paymentMode(booking.getPaymentMode())
                .paymentStatus(booking.getPaymentStatus())
                .paymentGateway(booking.getPaymentGateway())
                .paymentSessionId(booking.getPaymentSessionId())
                .paymentReference(booking.getPaymentReference())
                .paidAt(booking.getPaidAt())
                .amount(booking.getAmount())
                .bookedAt(booking.getBookedAt())
                .bookingStatus(normalizeResponseStatus(booking.getBookingStatus()))
                .lockExpiresAt(booking.getLockExpiresAt())
                .build();
    }

    private BookingHistoryResponse toHistoryResponse(Booking booking, RouteReview review) {
        List<Integer> seatNumbers = extractActiveSeatNumbers(booking);
        return BookingHistoryResponse.builder()
                .bookingId(booking.getId())
                .pnr(booking.getPnr())
                .refundAmount(booking.getRefundAmount())
                .refundPercent(booking.getRefundPercent())
                .refundSlabMinHours(booking.getRefundSlabMinHours())
                .boardingStop(StopResponse.of(booking.getBoardingStop()))
                .droppingStop(StopResponse.of(booking.getDroppingStop()))
                .tripScheduleId(booking.getTripSchedule().getId())
                .routeId(booking.getTripSchedule().getRoute().getId())
                .travelDate(booking.getTripSchedule().getTravelDate())
                .departureTime(booking.getTripSchedule().getDepartureTime())
                .arrivalTime(booking.getTripSchedule().getArrivalTime())
                .source(booking.getTripSchedule().getRoute().getSource())
                .destination(booking.getTripSchedule().getRoute().getDestination())
                .busNumber(booking.getTripSchedule().getBus().getBusNumber())
                .busType(booking.getTripSchedule().getBus().getBusType().name())
                .boardingPoint(booking.getTripSchedule().getBoardingPoint())
                .boardingNotes(booking.getTripSchedule().getBoardingNotes())
                .droppingPoint(booking.getTripSchedule().getDroppingPoint())
                .droppingNotes(booking.getTripSchedule().getDroppingNotes())
                .seatNumbers(seatNumbers)
                .seatNumber(seatNumbers.isEmpty() ? null : seatNumbers.get(0))
                .passengerName(booking.getPassengerName())
                .passengerPhone(booking.getPassengerPhone())
                .paymentMode(booking.getPaymentMode())
                .paymentStatus(booking.getPaymentStatus())
                .paymentGateway(booking.getPaymentGateway())
                .paymentReference(booking.getPaymentReference())
                .paidAt(booking.getPaidAt())
                .amount(booking.getAmount())
                .bookedAt(booking.getBookedAt())
                .bookingStatus(normalizeResponseStatus(booking.getBookingStatus()))
                .cancelledAt(booking.getCancelledAt())
                .cancelledByUserId(
                        booking.getCancelledByUser() != null ? booking.getCancelledByUser().getId() : null)
                .cancelledByName(
                        booking.getCancelledByUser() != null ? booking.getCancelledByUser().getName() : null)
                .cancelledByEmail(
                        booking.getCancelledByUser() != null ? booking.getCancelledByUser().getEmail() : null)
                .bookedByUserId(booking.isGuestBooking() ? null : booking.getBookedByUser().getId())
                .bookedByName(booking.isGuestBooking() ? null : booking.getBookedByUser().getName())
                .bookedByEmail(booking.isGuestBooking() ? booking.getContactEmail() : booking.getBookedByUser().getEmail())
                .guestBooking(booking.isGuestBooking())
                .reviewEligible(review != null || (
                        booking.getBookingStatus().isBookedState()
                                && !booking.getTripSchedule().getTravelDate().isAfter(LocalDate.now())))
                .reviewId(review != null ? review.getId() : null)
                .reviewRating(review != null ? review.getRating() : null)
                .reviewTitle(review != null ? review.getTitle() : null)
                .reviewComment(review != null ? review.getComment() : null)
                .build();
    }

    private BookingStatus normalizeResponseStatus(BookingStatus status) {
        return status == BookingStatus.CONFIRMED ? BookingStatus.BOOKED : status;
    }

    private List<Integer> extractActiveSeatNumbers(Booking booking) {
        if (booking.getBookingSeats() == null) {
            return List.of();
        }
        return booking.getBookingSeats().stream()
                .filter(bookingSeat -> Boolean.TRUE.equals(bookingSeat.getActive()))
                .map(bookingSeat -> bookingSeat.getSeat().getSeatNumber())
                .sorted(Comparator.naturalOrder())
                .toList();
    }
}
