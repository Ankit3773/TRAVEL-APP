const STEP_ORDER = ['search', 'buses', 'seats', 'points', 'payment', 'confirmation'];
const POLL_INTERVAL_MS = 10000;
const APP_CONFIG = window.NARAYAN_TRAVELS_CONFIG || {};
const API_BASE_URL = normalizeBaseUrl(APP_CONFIG.apiBaseUrl || '');
// Bookings open for a rolling window starting today (today + the next N-1 days).
// Mirrors the backend `app.booking.window-days`; defaults to 7.
const BOOKING_WINDOW_DAYS = Math.max(parseInt(APP_CONFIG.bookingWindowDays, 10) || 7, 1);

const elements = {
  routes: document.getElementById('route-list'),
  tourismRoutes: document.getElementById('tourism-route-list'),
  scheduleList: document.getElementById('schedule-list'),
  seatSummary: document.getElementById('seat-summary'),
  seatGrid: document.getElementById('seat-grid'),
  searchForm: document.getElementById('search-form'),
  searchStatus: document.getElementById('search-status'),
  bookingForm: document.getElementById('booking-form'),
  bookingStatus: document.getElementById('booking-status'),
  seatContinue: document.getElementById('seat-continue'),
  boardingStopList: document.getElementById('boarding-stop-list'),
  droppingStopList: document.getElementById('dropping-stop-list'),
  stopsSampleNote: document.getElementById('stops-sample-note'),
  pointsStatus: document.getElementById('points-status'),
  myBookings: document.getElementById('my-bookings'),
  myBookingsSummary: document.getElementById('my-bookings-summary'),
  myBookingsPagination: document.getElementById('my-bookings-pagination'),
  myBookingsStatus: document.getElementById('my-bookings-status'),
  myBookingsRefresh: document.getElementById('my-bookings-refresh'),
  adminPanel: document.getElementById('admin-panel'),
  adminStatus: document.getElementById('admin-status'),
  adminBookings: document.getElementById('admin-bookings'),
  adminBookingsSummary: document.getElementById('admin-bookings-summary'),
  adminBookingsPagination: document.getElementById('admin-bookings-pagination'),
  adminBookingsStatus: document.getElementById('admin-bookings-status'),
  adminBookingsRefresh: document.getElementById('admin-bookings-refresh'),
  adminMetrics: document.getElementById('admin-metrics'),
  adminTrendRange: document.getElementById('admin-trend-range'),
  adminTrendSummary: document.getElementById('admin-trend-summary'),
  adminTrendChart: document.getElementById('admin-trend-chart'),
  adminTrendsRefresh: document.getElementById('admin-trends-refresh'),
  adminMonitoring: document.getElementById('admin-monitoring'),
  adminMonitorRefresh: document.getElementById('admin-monitor-refresh'),
  travelDate: document.getElementById('travel-date'),
  journeyDateText: document.getElementById('journey-date-text'),
  journeyDayHint: document.getElementById('journey-day-hint'),
  todayDateBtn: document.getElementById('date-today-btn'),
  tomorrowDateBtn: document.getElementById('date-tomorrow-btn'),
  dateContent: document.querySelector('.date-content'),
  stepper: document.getElementById('stepper'),
  flowStatus: document.getElementById('flow-status'),
  busListCopy: document.getElementById('bus-list-copy'),
  journeySummary: document.getElementById('journey-summary'),
  paymentSummary: document.getElementById('payment-summary'),
  paymentActionTitle: document.getElementById('payment-action-title'),
  paymentActionCopy: document.getElementById('payment-action-copy'),
  paymentActionBtn: document.getElementById('payment-action-btn'),
  paymentStatus: document.getElementById('payment-status'),
  confirmationCard: document.getElementById('confirmation-card'),
  views: {
    search: document.getElementById('view-search'),
    buses: document.getElementById('view-buses'),
    seats: document.getElementById('view-seats'),
    points: document.getElementById('view-points'),
    payment: document.getElementById('view-payment'),
    confirmation: document.getElementById('view-confirmation')
  }
};

const state = {
  currentStep: 'search',
  routeList: [],
  tourismRouteList: [],
  schedules: [],
  // What the customer last searched for, so the journey snapshot can show it before a bus is picked.
  lastSearch: null,
  selectedSchedule: null,
  selectedSeat: null,
  seatData: null,
  pendingTraveller: null,
  paymentDraft: null,
  confirmation: null,
  seatPoller: null,
  myBookingsPage: {
    status: '',
    page: 0,
    size: 5
  },
  adminBookingsPage: {
    status: '',
    page: 0,
    size: 6
  },
  adminTrendRangeDays: 7
};

function escapeHtml(str) {
  if (str == null) return '';
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}
const e = escapeHtml;

function normalizeBaseUrl(value) {
  if (!value) return '';
  return value.endsWith('/') ? value.slice(0, -1) : value;
}

function resolveApiUrl(path) {
  if (!path) return path;
  if (/^https?:\/\//i.test(path)) return path;
  if (!path.startsWith('/')) return path;
  return `${API_BASE_URL}${path}`;
}

function toIsoDate(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function parseIsoDate(isoDate) {
  const [year, month, day] = isoDate.split('-').map(Number);
  return new Date(year, month - 1, day);
}

function formatJourneyDate(isoDate) {
  if (!isoDate) return '--';
  const date = parseIsoDate(isoDate);
  const text = date.toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' });
  const [day, month, year] = text.split(' ');
  return `${day} ${month}, ${year}`;
}

function formatDisplayDate(isoDate) {
  if (!isoDate) return '-';
  return parseIsoDate(isoDate).toLocaleDateString('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric'
  });
}

function formatTime(timeValue) {
  if (!timeValue) return '-';
  return timeValue.slice(0, 5);
}

function formatAmount(amount) {
  if (amount == null) return '-';
  return `₹${Number(amount).toFixed(0)}`;
}

// Refunds can have paise (75% of ₹330 is ₹247.50), so never round them to whole rupees.
function formatExactAmount(amount) {
  if (amount == null) return '-';
  const value = Number(amount);
  return `₹${Number.isInteger(value) ? value : value.toFixed(2)}`;
}

function formatDateTime(dateTimeValue) {
  if (!dateTimeValue) return '-';
  const date = new Date(dateTimeValue);
  if (Number.isNaN(date.getTime())) return '-';
  return date.toLocaleString('en-IN', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit'
  });
}

function journeyHint(isoDate) {
  if (!isoDate) return '(Select date)';
  const selected = parseIsoDate(isoDate);
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const tomorrow = new Date(today);
  tomorrow.setDate(tomorrow.getDate() + 1);
  selected.setHours(0, 0, 0, 0);

  if (selected.getTime() === today.getTime()) return '(Today)';
  if (selected.getTime() === tomorrow.getTime()) return '(Tomorrow)';
  return `(${selected.toLocaleDateString('en-US', { weekday: 'long' })})`;
}

function refreshJourneyDateUI() {
  const today = toIsoDate(new Date());
  const tomorrow = toIsoDate(new Date(Date.now() + 24 * 60 * 60 * 1000));
  // Last bookable date: today + (window - 1) days, so the picker only opens the window.
  const maxDate = toIsoDate(new Date(Date.now() + (BOOKING_WINDOW_DAYS - 1) * 24 * 60 * 60 * 1000));

  // Keep the picker inside the booking window: no past dates, nothing past the horizon.
  elements.travelDate.min = today;
  elements.travelDate.max = maxDate;

  // If the input somehow holds a past date (stale value, manual entry), snap to today;
  // if it's beyond the window, snap back to the last bookable date.
  if (elements.travelDate.value && elements.travelDate.value < today) {
    elements.travelDate.value = today;
  } else if (elements.travelDate.value && elements.travelDate.value > maxDate) {
    elements.travelDate.value = maxDate;
  }

  const selectedDate = elements.travelDate.value;
  elements.journeyDateText.textContent = formatJourneyDate(selectedDate);
  elements.journeyDayHint.textContent = journeyHint(selectedDate);
  elements.todayDateBtn.classList.toggle('active', selectedDate === today);
  elements.tomorrowDateBtn.classList.toggle('active', selectedDate === tomorrow);
}

function setJourneyDate(offsetDays) {
  const date = new Date();
  date.setHours(0, 0, 0, 0);
  date.setDate(date.getDate() + offsetDays);
  elements.travelDate.value = toIsoDate(date);
  refreshJourneyDateUI();
}

function currentUser() {
  const raw = localStorage.getItem('authUser');
  if (!raw) return null;
  try {
    return JSON.parse(raw);
  } catch {
    return null;
  }
}

function isAdmin() {
  return currentUser()?.role === 'ADMIN';
}

function getToken() {
  return localStorage.getItem('authToken');
}

// Same rule as the server (PhoneNumbers.java): strip +91 / 91 / 0 and separators, then
// 10 digits starting 6-9. Returns the 10 digits, or null.
function normalizeIndianMobile(raw) {
  const value = String(raw || '').trim();
  if (!value || !/^[+\d\s().-]+$/.test(value)) return null;
  let digits = value.replace(/\D/g, '');
  if (digits.length === 12 && digits.startsWith('91')) digits = digits.slice(2);
  else if (digits.length === 11 && digits.startsWith('0')) digits = digits.slice(1);
  return /^[6-9]\d{9}$/.test(digits) ? digits : null;
}

const GENDER_LABELS = { FEMALE: 'Female', MALE: 'Male', OTHER: 'Other' };

// Without a login the booking goes through /api/guest/bookings: online payment only.
function syncGuestPaymentOptions() {
  const select = document.getElementById('book-payment');
  const hint = document.getElementById('book-guest-hint');
  if (!select) return;
  const guest = !getToken();
  const payOnBoard = select.querySelector('option[value="PAY_ON_BOARD"]');
  if (payOnBoard) payOnBoard.disabled = guest;
  if (guest) select.value = 'ONLINE';
  hint?.classList.toggle('hidden', !guest);
}

function normalizeBookingStatus(status) {
  return status === 'CONFIRMED' ? 'BOOKED' : status;
}

function formatSeatNumbers(booking) {
  if (Array.isArray(booking.seatNumbers) && booking.seatNumbers.length > 0) {
    return booking.seatNumbers.join(', ');
  }
  return booking.seatNumber ?? '-';
}

function formatPaymentStatus(booking) {
  return booking.paymentStatus || 'PENDING';
}

// Customer-facing wording for the enums the API returns.
// Every bus in the fleet is a seater, so AC / NON_AC read as "AC Seater" / "Non-AC Seater".
const BUS_TYPE_LABELS = {
  AC: 'AC Seater',
  NON_AC: 'Non-AC Seater',
  SLEEPER: 'Sleeper',
  SEATER: 'Seater'
};

function busTypeLabel(busType) {
  return BUS_TYPE_LABELS[busType] || busType || '';
}

function paymentModeLabel(mode) {
  return mode === 'ONLINE' ? 'Pay online' : mode === 'PAY_ON_BOARD' ? 'Pay on board' : '-';
}

function paymentLabel(booking) {
  if (booking.paymentMode === 'PAY_ON_BOARD') return 'Pay on board';
  return formatPaymentStatus(booking) === 'PAID' ? 'Paid online' : 'Payment pending';
}

function bookingStatusLabel(status) {
  const normalized = normalizeBookingStatus(status);
  return normalized === 'BOOKED' ? 'Booked' : normalized === 'CANCELLED' ? 'Cancelled' : normalized || '-';
}

function statusFilterLabel(status) {
  return status ? bookingStatusLabel(status).toLowerCase() : 'this filter';
}

async function api(url, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (options.body) headers['Content-Type'] = 'application/json';
  if (options.auth && getToken()) headers.Authorization = `Bearer ${getToken()}`;

  const res = await fetch(resolveApiUrl(url), { ...options, headers });
  const isJson = res.headers.get('content-type')?.includes('application/json');
  const body = isJson ? await res.json() : null;
  if (!res.ok) {
    const err = new Error(body?.error || 'Request failed');
    err.code = body?.code || null;
    throw err;
  }
  return body;
}

function setFlowStep(step, statusMessage) {
  state.currentStep = step;
  const currentIndex = STEP_ORDER.indexOf(step);

  STEP_ORDER.forEach((stepName, index) => {
    const view = elements.views[stepName];
    if (view) {
      view.classList.toggle('hidden', stepName !== step);
      view.classList.toggle('active', stepName === step);
    }

    const stepItem = elements.stepper?.querySelector(`[data-step="${stepName}"]`);
    if (!stepItem) return;
    stepItem.classList.remove('active', 'complete');
    if (index < currentIndex) stepItem.classList.add('complete');
    if (index === currentIndex) stepItem.classList.add('active');
  });

  if (elements.flowStatus) {
    elements.flowStatus.textContent = statusMessage || flowMessageForStep(step);
  }
  if (step !== 'seats') {
    stopSeatPolling();
  }
  updateJourneySummary();
}

function flowMessageForStep(step) {
  switch (step) {
    case 'search':
      return 'Start by searching a route.';
    case 'buses':
      return 'Review matching schedules and choose one bus.';
    case 'seats':
      return 'Choose a free seat.';
    case 'points':
      return 'Choose where you get on and off, then add traveller details.';
    case 'payment':
      return 'Review the trip and finish the payment step.';
    case 'confirmation':
      return 'Booking confirmed. The final summary is ready.';
    default:
      return 'Continue the booking flow.';
  }
}

function searchRouteLabel(search) {
  if (!search) return null;
  if (search.source && search.destination) return `${search.source} → ${search.destination}`;
  if (search.source) return `From ${search.source}`;
  if (search.destination) return `To ${search.destination}`;
  return null;
}

function scheduleRouteLabel(schedule) {
  if (!schedule) return searchRouteLabel(state.lastSearch) || 'Not selected';
  return `${schedule.route.source} → ${schedule.route.destination}`;
}

function selectedPaymentLabel() {
  if (state.confirmation) {
    return paymentLabel(state.confirmation);
  }
  if (state.pendingTraveller) {
    return paymentModeLabel(state.pendingTraveller.paymentMode);
  }
  return 'Not selected';
}

function updateJourneySummary() {
  const schedule = state.selectedSchedule;
  const date = state.confirmation?.travelDate || schedule?.travelDate || state.lastSearch?.date;
  const busLabel = busTypeLabel(state.confirmation?.busType || schedule?.bus?.busType);
  const seatLabel = state.confirmation
    ? formatSeatNumbers(state.confirmation)
    : state.selectedSeat ?? 'Not selected';

  elements.journeySummary.innerHTML = `
    <div><span>Route</span><strong>${e(scheduleRouteLabel(schedule))}</strong></div>
    <div><span>Date</span><strong>${date ? formatDisplayDate(date) : 'Not selected'}</strong></div>
    <div><span>Bus</span><strong>${e(busLabel) || 'Not selected'}</strong></div>
    <div><span>Seat</span><strong>${seatLabel}</strong></div>
    <div><span>Payment</span><strong>${selectedPaymentLabel()}</strong></div>
  `;
}

function renderRoutes(routes) {
  state.routeList = routes;
  if (!routes.length) {
    elements.routes.innerHTML = '<div class="item muted">No routes found.</div>';
    return;
  }

  elements.routes.innerHTML = routes
    .map(route => `
      <div class="item">
        <div class="row"><strong>${e(route.source)} → ${e(route.destination)}</strong><span>${e(route.distanceKm)} km</span></div>
        <div class="row muted"><span>${route.tourismRoute ? 'Tourism route' : 'Regular route'}</span><span>${route.active ? 'Active' : 'Inactive'}</span></div>
      </div>
    `)
    .join('');
}

function renderTourismRoutes(routes) {
  state.tourismRouteList = routes;
  if (!routes.length) {
    elements.tourismRoutes.innerHTML = '<div class="item muted">No tourism routes available right now.</div>';
    return;
  }

  elements.tourismRoutes.innerHTML = routes
    .map(route => `
      <div class="item">
        <div class="row"><strong>${e(route.source)} → ${e(route.destination)}</strong><span>${e(route.distanceKm)} km</span></div>
        <div class="row muted"><span>Tourism Route</span><span>AC Fleet Circuit</span></div>
      </div>
    `)
    .join('');
}

function renderSchedules(schedules) {
  state.schedules = schedules;
  if (!schedules.length) {
    elements.scheduleList.innerHTML = '<div class="item muted">No schedules for selected search.</div>';
    return;
  }

  elements.scheduleList.innerHTML = schedules
    .map(schedule => `
      <article class="bus-card">
        <div class="bus-card-top">
          <div>
            <h4>${e(schedule.route.source)} → ${e(schedule.route.destination)}</h4>
            <p class="bus-type-label">${e(busTypeLabel(schedule.bus.busType))}</p>
          </div>
          <strong>${formatAmount(schedule.baseFare)}</strong>
        </div>
        <div class="bus-line">
          <span class="bus-chip">${formatDisplayDate(schedule.travelDate)}</span>
          <span class="bus-chip">${formatTime(schedule.departureTime)} - ${formatTime(schedule.arrivalTime)}</span>
          <span class="bus-chip">${schedule.route.distanceKm} km</span>
        </div>
        <div class="summary-row summary-row-bus">
          <span class="hint">${schedule.boardingPoint ? `Boards at ${e(schedule.boardingPoint)}` : ''}</span>
          <button type="button" data-schedule-id="${schedule.id}">Choose Seats</button>
        </div>
      </article>
    `)
    .join('');

  elements.scheduleList.querySelectorAll('[data-schedule-id]').forEach(button => {
    button.addEventListener('click', () => {
      const scheduleId = Number(button.dataset.scheduleId);
      const selected = state.schedules.find(schedule => schedule.id === scheduleId);
      if (!selected) return;
      state.selectedSchedule = selected;
      state.selectedSeat = null;
      state.pendingTraveller = null;
      state.paymentDraft = null;
      state.confirmation = null;
      loadSeats(scheduleId, true);
    });
  });
}

function renderSeats(data) {
  state.seatData = data;
  const closed = data.bookingOpen === false;
  const lockedSeats = data.lockedSeats || [];
  const booked = new Set(data.bookedSeats || []);
  const locked = new Set(lockedSeats);
  const available = new Set(data.availableSeats || []);

  if (!closed && state.selectedSeat && !available.has(state.selectedSeat)) {
    state.selectedSeat = null;
    hideTravellerStep();
    elements.bookingStatus.textContent = 'The previously selected seat is no longer available. Choose another seat.';
    elements.bookingStatus.className = 'summary status-err';
  }

  elements.seatSummary.textContent =
    `${data.availableSeats.length} of ${data.totalSeats} seats available`;

  elements.seatGrid.innerHTML = Array.from({ length: data.totalSeats }, (_, index) => index + 1)
    .map(num => {
      const isBooked = booked.has(num);
      const isLocked = locked.has(num);
      const cls = isBooked
        ? 'seat booked'
        : isLocked
          ? 'seat locked'
          : closed
            ? 'seat closed'
            : `seat available${state.selectedSeat === num ? ' selected' : ''}`;
      return `<div class="${cls}" data-seat="${num}"${closed ? ' aria-disabled="true"' : ''}>${num}</div>`;
    })
    .join('');

  if (closed) {
    showBookingClosed();
    return;
  }

  elements.seatGrid.querySelectorAll('.seat.available').forEach(seatEl => {
    seatEl.addEventListener('click', async () => {
      const seatNumber = Number(seatEl.dataset.seat);
      // No login needed: guests book with a mobile number (see handlePaymentAction).
      state.selectedSeat = seatNumber;
      syncGuestPaymentOptions();
      document.getElementById('book-seat').value = state.selectedSeat;
      document.getElementById('seat-continue-number').textContent = state.selectedSeat;
      elements.seatContinue.classList.remove('hidden');
      elements.bookingStatus.textContent = `Seat ${state.selectedSeat} selected. Continue to choose your boarding point.`;
      elements.bookingStatus.className = 'summary status-ok';
      renderSeats(state.seatData);
      updateJourneySummary();
    });
  });
}

function startSeatPolling() {
  stopSeatPolling();
  if (!state.selectedSchedule) return;
  state.seatPoller = window.setInterval(() => {
    if (state.currentStep !== 'seats' || !state.selectedSchedule) return;
    loadSeats(state.selectedSchedule.id, false, true);
  }, POLL_INTERVAL_MS);
}

function stopSeatPolling() {
  if (state.seatPoller) {
    window.clearInterval(state.seatPoller);
    state.seatPoller = null;
  }
}

// Set by the server (BookingCutoffPolicy) when a trip is past its booking cutoff.
const BOOKING_CLOSED_CODE = 'BOOKING_CLOSED';

function bookingClosedMessage() {
  const time = (state.selectedSchedule?.departureTime || '').slice(0, 5);
  return time ? `Booking for this bus has closed (departs at ${time})` : 'Booking for this bus has closed';
}

// The trip no longer sells seats: stop polling, drop the pending seat (the server has already
// released any hold) and leave the seat map read-only.
function showBookingClosed() {
  stopSeatPolling();
  const message = bookingClosedMessage();
  elements.seatGrid.querySelectorAll('.seat.available').forEach(seatEl => {
    seatEl.classList.remove('available', 'selected');
    seatEl.classList.add('closed');
    seatEl.setAttribute('aria-disabled', 'true');
  });
  elements.seatSummary.textContent = message;
  if (state.currentStep !== 'seats' && state.currentStep !== 'payment') return;

  state.selectedSeat = null;
  state.pendingTraveller = null;
  state.paymentDraft = null;
  hideTravellerStep();
  elements.bookingStatus.textContent = message;
  elements.bookingStatus.className = 'summary status-err';
  elements.paymentStatus.textContent = message;
  elements.paymentStatus.className = 'summary status-err';
  renderPaymentSummary();
  refreshPaymentAction();
  updateJourneySummary();
}

async function loadRoutes() {
  try {
    const routes = await api('/api/routes');
    renderRoutes(routes);
    populateRouteOptions(routes);
  } catch {
    elements.routes.innerHTML = '<div class="item muted">Failed to load routes.</div>';
  }
}

// Fill the From/To autocomplete lists with the real cities we actually run,
// so people pick a valid route instead of guessing and getting an empty search.
function populateRouteOptions(routes) {
  if (!Array.isArray(routes)) return;
  const fill = (listId, values) => {
    const list = document.getElementById(listId);
    if (!list) return;
    list.innerHTML = Array.from(new Set(values.filter(Boolean)))
      .sort()
      .map(city => `<option value="${e(city)}"></option>`)
      .join('');
  };
  fill('source-options', routes.map(r => r.source));
  fill('destination-options', routes.map(r => r.destination));
}

async function loadTourismRoutes() {
  try {
    renderTourismRoutes(await api('/api/routes/tourism'));
  } catch {
    elements.tourismRoutes.innerHTML = '<div class="item muted">Failed to load tourism routes.</div>';
  }
}

async function loadSchedules(params = '') {
  try {
    const schedules = await api(`/api/schedules${params}`);
    renderSchedules(schedules);
    return schedules;
  } catch {
    elements.scheduleList.innerHTML = '<div class="item muted">Failed to load schedules.</div>';
    return null;
  }
}

async function loadSeats(scheduleId, activateStep = true, silent = false) {
  state.selectedSchedule = state.selectedSchedule || state.schedules.find(schedule => schedule.id === Number(scheduleId)) || null;
  if (!silent) {
    state.selectedSeat = null;
    state.pendingTraveller = null;
    state.paymentDraft = null;
    state.confirmation = null;
    hideTravellerStep();
    elements.paymentStatus.textContent = '';
    elements.bookingStatus.textContent = '';
  }

  if (!silent) loadCancellationPolicy(scheduleId);

  try {
    const data = await api(`/api/schedules/${scheduleId}/seats`);
    renderSeats(data);
    if (activateStep) {
      setFlowStep('seats', `Choose a seat for ${scheduleRouteLabel(state.selectedSchedule)}.`);
    }
    if ((activateStep || state.currentStep === 'seats') && data.bookingOpen !== false) {
      startSeatPolling();
    }
  } catch {
    elements.seatSummary.textContent = 'Failed to load seat availability.';
    elements.seatGrid.innerHTML = '';
  }
}

// Refund table for the chosen trip (GET /api/schedules/{id}/cancellation-policy), shown before
// booking. The rupee amounts are for one seat at this trip's fare.
async function loadCancellationPolicy(scheduleId) {
  const section = document.getElementById('cancellation-policy');
  const body = document.getElementById('cancellation-policy-rows');
  if (!section || !body) return;
  section.classList.add('hidden');
  try {
    const policy = await api(`/api/schedules/${scheduleId}/cancellation-policy`);
    if (state.selectedSchedule?.id !== Number(scheduleId)) return; // another bus was picked meanwhile
    const fare = Number(state.selectedSchedule?.baseFare || 0);
    body.innerHTML = policy.rows.map(row => {
      const hours = row.maxHoursBefore == null
        ? `${row.minHoursBefore}+ hrs before departure`
        : row.minHoursBefore === 0
          ? `Less than ${row.maxHoursBefore} hrs before departure`
          : `${row.minHoursBefore}–${row.maxHoursBefore} hrs before departure`;
      const when = row.maxHoursBefore == null
        ? `Until ${formatDateTime(row.until)}`
        : row.minHoursBefore === 0
          ? `After ${formatDateTime(row.from)}, until departure`
          : `After ${formatDateTime(row.from)}, until ${formatDateTime(row.until)}`;
      const money = fare > 0 ? ` <span class="muted">(${formatExactAmount(Math.round(fare * row.refundPercent) / 100)} per seat)</span>` : '';
      const rowClass = row.appliesNow ? ' class="is-current"' : row.passed ? ' class="is-passed"' : '';
      const tag = row.appliesNow ? ' <span class="policy-tag">Now</span>' : row.passed ? ' <span class="muted">(passed)</span>' : '';
      return `<tr${rowClass}><td><strong>${e(hours)}</strong>${tag}<br><span class="muted">${e(when)}</span></td>`
        + `<td><strong>${e(row.refundPercent)}%</strong>${money}</td></tr>`;
    }).join('');
    section.classList.remove('hidden');
  } catch {
    // The policy table is extra information; booking still works without it.
  }
}

function hideTravellerStep() {
  elements.bookingForm.classList.add('hidden');
  elements.seatContinue?.classList.add('hidden');
}

// ----- Boarding and dropping points (the step between seats and traveller details) -----

function formatStopTime(stop) {
  const time = stop.time ? stop.time.slice(11, 16) : '-';
  const travelDate = state.selectedSchedule?.travelDate;
  return stop.time && travelDate && stop.time.slice(0, 10) !== travelDate ? `${time} (next day)` : time;
}

function stopLabel(stop) {
  return stop ? `${stop.name}, ${formatStopTime(stop)}` : '-';
}

function renderStopOptions(container, stops, groupName, chosenId) {
  if (!stops.length) {
    container.innerHTML = '<p class="hint">No stops listed for this bus.</p>';
    return;
  }
  // One stop: pick it for the customer. Several: keep their earlier choice, if any.
  const selectedId = stops.length === 1 ? stops[0].id : chosenId;
  container.innerHTML = stops.map(stop => `
    <label class="stop-option">
      <input type="radio" name="${groupName}" value="${e(stop.id)}"${stop.id === selectedId ? ' checked' : ''} />
      <span class="stop-time">${e(formatStopTime(stop))}</span>
      <span class="stop-text">
        <strong>${e(stop.name)}</strong>
        ${stop.landmark ? `<small>${e(stop.landmark)}</small>` : ''}
      </span>
    </label>`).join('');
}

async function openPointsStep() {
  if (!state.selectedSchedule || !state.selectedSeat) return;
  const scheduleId = state.selectedSchedule.id;
  if (state.stops?.scheduleId !== scheduleId) {
    state.stops = null;
    state.chosenStops = { boardingId: null, droppingId: null };
  }
  elements.pointsStatus.textContent = '';
  elements.pointsStatus.className = 'summary';
  try {
    if (!state.stops) {
      state.stops = { scheduleId, ...(await api(`/api/schedules/${scheduleId}/stops`)) };
    }
  } catch (error) {
    elements.bookingStatus.textContent = error.message || 'Could not load the boarding points. Try again.';
    elements.bookingStatus.className = 'summary status-err';
    return;
  }
  const { boarding = [], dropping = [] } = state.stops;
  renderStopOptions(elements.boardingStopList, boarding, 'boarding-stop', state.chosenStops.boardingId);
  renderStopOptions(elements.droppingStopList, dropping, 'dropping-stop', state.chosenStops.droppingId);
  elements.stopsSampleNote.classList.toggle('hidden', ![...boarding, ...dropping].some(stop => stop.sample));
  elements.bookingForm.classList.remove('hidden');
  setFlowStep('points');
}

function chosenStop(groupName, stops) {
  const input = document.querySelector(`input[name="${groupName}"]:checked`);
  return input ? stops.find(stop => String(stop.id) === input.value) || null : null;
}

function renderPaymentSummary() {
  const schedule = state.selectedSchedule;
  const pending = state.pendingTraveller;
  if (!schedule || !pending) {
    elements.paymentSummary.innerHTML = '<div><span>Status</span><strong>No pending booking</strong></div>';
    return;
  }

  elements.paymentSummary.innerHTML = `
    <div><span>Route</span><strong>${e(schedule.route.source)} → ${e(schedule.route.destination)}</strong></div>
    <div><span>Date</span><strong>${formatDisplayDate(schedule.travelDate)}</strong></div>
    <div><span>Bus</span><strong>${e(busTypeLabel(schedule.bus.busType))}</strong></div>
    <div><span>Time</span><strong>${formatTime(schedule.departureTime)} - ${formatTime(schedule.arrivalTime)}</strong></div>
    <div><span>Seat</span><strong>${e(state.selectedSeat)}</strong></div>
    ${pending.boardingStop ? `<div><span>Boarding</span><strong>${e(stopLabel(pending.boardingStop))}</strong></div>` : ''}
    ${pending.droppingStop ? `<div><span>Dropping</span><strong>${e(stopLabel(pending.droppingStop))}</strong></div>` : ''}
    <div><span>Passenger</span><strong>${e(pending.passengerName)} (${e(pending.passengerAge)}, ${e(GENDER_LABELS[pending.passengerGender] || '')})</strong></div>
    <div><span>Phone</span><strong>${e(pending.passengerPhone)}</strong></div>
    <div><span>Fare</span><strong>${formatAmount(schedule.baseFare)}</strong></div>
    <div><span>Payment</span><strong>${e(paymentModeLabel(pending.paymentMode))}</strong></div>
  `;
}

function refreshPaymentAction() {
  const pending = state.pendingTraveller;
  if (!pending) {
    elements.paymentActionTitle.textContent = 'Payment';
    elements.paymentActionCopy.textContent = "Choose how you'd like to pay.";
    elements.paymentActionBtn.textContent = 'Continue';
    elements.paymentActionBtn.disabled = true;
    return;
  }

  elements.paymentActionBtn.disabled = false;

  if (pending.paymentMode === 'ONLINE' && !state.paymentDraft) {
    elements.paymentActionTitle.textContent = 'Pay online';
    elements.paymentActionCopy.textContent = 'We hold your seat for a few minutes while you pay.';
    elements.paymentActionBtn.textContent = 'Start payment';
    return;
  }

  if (pending.paymentMode === 'ONLINE' && state.paymentDraft) {
    elements.paymentActionTitle.textContent = 'Complete payment';
    elements.paymentActionCopy.textContent = 'Your seat is held. Complete the payment to confirm your booking.';
    elements.paymentActionBtn.textContent = 'Complete payment';
    return;
  }

  elements.paymentActionTitle.textContent = 'Pay on board';
  elements.paymentActionCopy.textContent = 'Pay the conductor when you board. Your seat is confirmed now.';
  elements.paymentActionBtn.textContent = 'Confirm booking';
}

function renderConfirmation(booking) {
  // The PNR (with the mobile number) is how the customer finds or cancels the ticket later.
  const pnrRow = booking.pnr
    ? `<div class="confirmation-row"><span>PNR</span><strong class="pnr-value">${e(booking.pnr)}</strong></div>`
    : `<div class="confirmation-row"><span>Booking ID</span><strong>#${e(booking.bookingId)}</strong></div>`;
  const pnrNote = booking.pnr
    ? `<p class="hint confirmation-pnr-note">Save this PNR. With your mobile number it lets you <a href="/ticket.html?pnr=${encodeURIComponent(booking.pnr)}">find or cancel this ticket</a>, with or without an account.</p>`
    : '';
  elements.confirmationCard.innerHTML = `
    ${pnrRow}
    <div class="confirmation-row"><span>Route</span><strong>${e(booking.source)} → ${e(booking.destination)}</strong></div>
    <div class="confirmation-row"><span>Bus</span><strong>${e(busTypeLabel(booking.busType))}</strong></div>
    <div class="confirmation-row"><span>Travel</span><strong>${formatDisplayDate(booking.travelDate)} | ${formatTime(booking.departureTime)}</strong></div>
    <div class="confirmation-row"><span>Seats</span><strong>${e(formatSeatNumbers(booking))}</strong></div>
    ${booking.boardingStop ? `<div class="confirmation-row"><span>Boarding</span><strong>${e(stopLabel(booking.boardingStop))}</strong></div>` : ''}
    ${booking.droppingStop ? `<div class="confirmation-row"><span>Dropping</span><strong>${e(stopLabel(booking.droppingStop))}</strong></div>` : ''}
    <div class="confirmation-row"><span>Passenger</span><strong>${e(booking.passengerName)}</strong></div>
    <div class="confirmation-row"><span>Status</span><strong>${e(bookingStatusLabel(booking.bookingStatus))}</strong></div>
    <div class="confirmation-row"><span>Payment</span><strong>${e(paymentLabel(booking))}</strong></div>
    <div class="confirmation-row"><span>Amount</span><strong>${formatAmount(booking.amount)}</strong></div>
    ${pnrNote}
  `;
}

function renderPagination(container, pageData, onPageChange) {
  if (!container || !pageData || pageData.totalPages <= 1) {
    if (container) {
      container.innerHTML = '';
      container.classList.add('hidden');
    }
    return;
  }

  const current = pageData.page || 0;
  const totalPages = pageData.totalPages || 0;
  const start = Math.max(0, current - 1);
  const end = Math.min(totalPages - 1, current + 1);
  const pageButtons = [];

  for (let page = start; page <= end; page += 1) {
    pageButtons.push(`
      <button type="button" class="page-btn${page === current ? ' active' : ''}" data-page="${page}">
        ${page + 1}
      </button>
    `);
  }

  container.innerHTML = `
    <div class="pagination-copy">Page ${current + 1} of ${totalPages}</div>
    <div class="pagination-actions">
      <button type="button" class="page-btn" data-page="${current - 1}" ${pageData.first ? 'disabled' : ''}>Prev</button>
      ${pageButtons.join('')}
      <button type="button" class="page-btn" data-page="${current + 1}" ${pageData.last ? 'disabled' : ''}>Next</button>
    </div>
  `;
  container.classList.remove('hidden');
  container.querySelectorAll('[data-page]').forEach(button => {
    button.addEventListener('click', () => {
      const nextPage = Number(button.dataset.page);
      if (Number.isNaN(nextPage) || nextPage < 0 || nextPage >= totalPages || nextPage === current) return;
      onPageChange(nextPage);
    });
  });
}

function renderMyBookings(pageData) {
  const items = pageData?.items || [];
  const statusLabel = statusFilterLabel(state.myBookingsPage.status);
  const startIndex = items.length ? state.myBookingsPage.page * state.myBookingsPage.size + 1 : 0;
  const endIndex = items.length ? startIndex + items.length - 1 : 0;

  if (!items.length) {
    elements.myBookingsSummary.textContent = `No bookings found for ${statusLabel}.`;
    elements.myBookings.innerHTML = '<div class="item muted">No booking history available for the selected filter.</div>';
    renderPagination(elements.myBookingsPagination, null, () => {});
    return;
  }

  elements.myBookingsSummary.textContent =
    `Showing ${startIndex}-${endIndex} of ${pageData.totalElements} booking(s)`;

  elements.myBookings.innerHTML = items.map(booking => `
    <div class="item">
      <div class="row">
        <strong>${e(booking.source)} → ${e(booking.destination)}</strong>
        <span class="info-pill">${e(bookingStatusLabel(booking.bookingStatus))} | ${e(paymentLabel(booking))}</span>
      </div>
      <div class="row muted">
        <span>Seat(s) ${e(formatSeatNumbers(booking))} | ${formatDisplayDate(booking.travelDate)} ${formatTime(booking.departureTime)}</span>
        <span>${formatAmount(booking.amount)}</span>
      </div>
      <div class="row muted">
        <span>Booked ${formatDateTime(booking.bookedAt)}</span>
        <span>${e(paymentModeLabel(booking.paymentMode))}</span>
      </div>
      <div class="row">
        <span class="muted">${booking.pnr ? `PNR ${e(booking.pnr)}` : `Booking #${e(booking.bookingId)}`}${booking.cancelledAt ? ` | Cancelled ${formatDateTime(booking.cancelledAt)}` : ''}${booking.refundAmount != null ? ` | Refund ${formatExactAmount(booking.refundAmount)} (${booking.refundPercent}%)` : ''}</span>
        ${normalizeBookingStatus(booking.bookingStatus) === 'BOOKED'
          ? `<button type="button" data-cancel="${e(booking.bookingId)}">Cancel</button>`
          : '<span class="muted">Cancelled</span>'}
      </div>
    </div>
  `).join('');

  renderPagination(elements.myBookingsPagination, pageData, nextPage => {
    state.myBookingsPage.page = nextPage;
    loadMyBookings();
  });

  elements.myBookings.querySelectorAll('[data-cancel]').forEach(button => {
    button.addEventListener('click', async () => {
      const bookingId = Number(button.dataset.cancel);
      let quote;
      try {
        // Ask first, so the customer sees the refund before deciding (nothing changes yet).
        quote = await api(`/api/bookings/${bookingId}/refund-quote`, { auth: true });
      } catch (err) {
        alert(err.message);
        return;
      }
      const refundLine = Number(quote.amountPaid) > 0
        ? `You will get ${formatExactAmount(quote.refundAmount)} back (${quote.refundPercent}% refund).`
        : 'Nothing was paid online, so there is no refund.';
      if (!window.confirm(`Cancel this booking? ${refundLine} The seat will be released.`)) return;

      try {
        await api(`/api/bookings/${bookingId}`, { method: 'DELETE', auth: true });
        await loadMyBookings();
        if (isAdmin()) {
          await loadAdminDashboard();
        }
        if (state.selectedSchedule) await loadSeats(state.selectedSchedule.id, false, true);
      } catch (err) {
        alert(err.message);
      }
    });
  });
}

async function loadMyBookings(options = {}) {
  if (!getToken()) {
    state.myBookingsPage.page = 0;
    elements.myBookingsSummary.textContent = 'Log in to see your bookings.';
    elements.myBookings.innerHTML = '<div class="item muted">Log in to see your bookings. '
      + '<button type="button" class="compact-btn" data-nt-open-login>Log in</button></div>';
    renderPagination(elements.myBookingsPagination, null, () => {});
    return;
  }

  if (options.resetPage) {
    state.myBookingsPage.page = 0;
  }

  state.myBookingsPage.status = elements.myBookingsStatus?.value || '';
  const params = new URLSearchParams({
    page: String(state.myBookingsPage.page),
    size: String(state.myBookingsPage.size)
  });
  if (state.myBookingsPage.status) {
    params.set('status', state.myBookingsPage.status);
  }

  try {
    const pageData = await api(`/api/my-bookings/paged?${params.toString()}`, { auth: true });
    if (pageData.totalPages > 0 && !pageData.items.length && state.myBookingsPage.page >= pageData.totalPages) {
      state.myBookingsPage.page = pageData.totalPages - 1;
      return loadMyBookings();
    }
    renderMyBookings(pageData);
  } catch (err) {
    elements.myBookingsSummary.textContent = 'Could not fetch booking history.';
    elements.myBookings.innerHTML = `<div class="item muted">${err.message}</div>`;
    renderPagination(elements.myBookingsPagination, null, () => {});
  }
}

function renderAdminBookings(pageData) {
  const items = pageData?.items || [];
  const statusLabel = statusFilterLabel(state.adminBookingsPage.status);
  const startIndex = items.length ? state.adminBookingsPage.page * state.adminBookingsPage.size + 1 : 0;
  const endIndex = items.length ? startIndex + items.length - 1 : 0;

  if (!items.length) {
    elements.adminBookingsSummary.textContent = `No admin bookings found for ${statusLabel}.`;
    elements.adminBookings.innerHTML = '<div class="item muted">No bookings matched the current admin filter.</div>';
    renderPagination(elements.adminBookingsPagination, null, () => {});
    return;
  }

  elements.adminBookingsSummary.textContent =
    `Showing ${startIndex}-${endIndex} of ${pageData.totalElements} booking(s) | Filter: ${statusLabel}`;

  elements.adminBookings.innerHTML = items.map(booking => `
    <div class="item">
      <div class="row">
        <strong>${e(booking.source)} -> ${e(booking.destination)}</strong>
        <span class="info-pill">${e(normalizeBookingStatus(booking.bookingStatus))} | ${e(formatPaymentStatus(booking))}</span>
      </div>
      <div class="row muted">
        <span>#${e(booking.bookingId)}${booking.pnr ? ` | PNR ${e(booking.pnr)}` : ''} | ${e(booking.busNumber)} | Seat(s) ${e(formatSeatNumbers(booking))}</span>
        <span>${booking.guestBooking ? `Guest · ${e(booking.passengerPhone)}` : e(booking.bookedByEmail || 'Unknown customer')}</span>
      </div>
      <div class="row muted">
        <span>${formatDisplayDate(booking.travelDate)} ${formatTime(booking.departureTime)} | Booked ${formatDateTime(booking.bookedAt)}</span>
        <span>${formatAmount(booking.amount)}</span>
      </div>
      <div class="row muted">
        <span>${e(booking.paymentMode)} / ${e(formatPaymentStatus(booking))}${booking.paymentGateway ? ` / ${e(booking.paymentGateway)}` : ''}</span>
        <span>${booking.cancelledAt ? `Cancelled by ${e(booking.cancelledByEmail || booking.cancelledByName || 'system')}` : 'Active booking record'}</span>
      </div>
    </div>
  `).join('');

  renderPagination(elements.adminBookingsPagination, pageData, nextPage => {
    state.adminBookingsPage.page = nextPage;
    loadAdminBookings();
  });
}

async function loadAdminBookings(options = {}) {
  if (!isAdmin()) return;

  if (options.resetPage) {
    state.adminBookingsPage.page = 0;
  }

  state.adminBookingsPage.status = elements.adminBookingsStatus?.value || '';
  const params = new URLSearchParams({
    page: String(state.adminBookingsPage.page),
    size: String(state.adminBookingsPage.size)
  });
  if (state.adminBookingsPage.status) {
    params.set('status', state.adminBookingsPage.status);
  }

  try {
    const pageData = await api(`/api/admin/bookings/paged?${params.toString()}`, { auth: true });
    if (pageData.totalPages > 0 && !pageData.items.length && state.adminBookingsPage.page >= pageData.totalPages) {
      state.adminBookingsPage.page = pageData.totalPages - 1;
      return loadAdminBookings();
    }
    renderAdminBookings(pageData);
  } catch (err) {
    elements.adminBookingsSummary.textContent = 'Could not fetch admin bookings.';
    elements.adminBookings.innerHTML = `<div class="item muted">${err.message}</div>`;
    renderPagination(elements.adminBookingsPagination, null, () => {});
  }
}

function renderAdminMetrics(metrics) {
  elements.adminMetrics.innerHTML = `
    <div class="metric"><div class="label">Total Bookings</div><div class="value">${metrics.totalBookings}</div></div>
    <div class="metric"><div class="label">Booked</div><div class="value">${metrics.confirmedBookings}</div></div>
    <div class="metric"><div class="label">Cancelled</div><div class="value">${metrics.cancelledBookings}</div></div>
    <div class="metric"><div class="label">Active Routes</div><div class="value">${metrics.activeRoutes}</div></div>
    <div class="metric"><div class="label">Active Buses</div><div class="value">${metrics.activeBuses}</div></div>
    <div class="metric"><div class="label">Active Schedules</div><div class="value">${metrics.activeSchedules}</div></div>
    <div class="metric"><div class="label">Upcoming Schedules</div><div class="value">${metrics.upcomingSchedules}</div></div>
    <div class="metric"><div class="label">Seat Capacity</div><div class="value">${metrics.totalSeatCapacity}</div></div>
    <div class="metric"><div class="label">Occupancy %</div><div class="value">${metrics.occupancyPercent}</div></div>
  `;
}

async function loadAdminMetrics() {
  if (!isAdmin()) return;
  try {
    const metrics = await api('/api/admin/metrics', { auth: true });
    renderAdminMetrics(metrics);
  } catch (err) {
    elements.adminMetrics.innerHTML = `<div class="item muted">${err.message}</div>`;
  }
}

function renderAdminTrends(trend) {
  const items = trend?.items || [];
  if (!items.length) {
    elements.adminTrendSummary.innerHTML = '<div class="item muted">No booking trend data is available for the selected date range.</div>';
    elements.adminTrendChart.innerHTML = '';
    return;
  }

  const maxVolume = Math.max(...items.map(point => point.confirmedBookings + point.cancelledBookings), 1);
  elements.adminTrendSummary.innerHTML = `
    <div class="metric panel-metric">
      <div class="label">Window</div>
      <div class="value">${trend.fromDate} to ${trend.toDate}</div>
    </div>
    <div class="metric panel-metric">
      <div class="label">Booked</div>
      <div class="value">${trend.totalConfirmedBookings}</div>
    </div>
    <div class="metric panel-metric">
      <div class="label">Cancelled</div>
      <div class="value">${trend.totalCancelledBookings}</div>
    </div>
    <div class="metric panel-metric">
      <div class="label">Revenue</div>
      <div class="value">${formatAmount(trend.totalConfirmedRevenue)}</div>
    </div>
  `;

  elements.adminTrendChart.innerHTML = items.map(point => {
    const confirmedWidth = ((point.confirmedBookings / maxVolume) * 100).toFixed(1);
    const cancelledWidth = ((point.cancelledBookings / maxVolume) * 100).toFixed(1);

    return `
      <div class="trend-row">
        <div class="trend-date">${formatDisplayDate(point.date)}</div>
        <div class="trend-bar-track">
          <span class="trend-bar confirmed" style="width:${confirmedWidth}%"></span>
          <span class="trend-bar cancelled" style="width:${cancelledWidth}%"></span>
        </div>
        <div class="trend-values">
          <span>B ${point.confirmedBookings}</span>
          <span>C ${point.cancelledBookings}</span>
          <strong>${formatAmount(point.confirmedRevenue)}</strong>
        </div>
      </div>
    `;
  }).join('');
}

async function loadAdminTrends() {
  if (!isAdmin()) return;

  state.adminTrendRangeDays = Number(elements.adminTrendRange?.value || state.adminTrendRangeDays || 7);
  const toDate = new Date();
  toDate.setHours(0, 0, 0, 0);
  const fromDate = new Date(toDate);
  fromDate.setDate(fromDate.getDate() - (state.adminTrendRangeDays - 1));

  const params = new URLSearchParams({
    fromDate: toIsoDate(fromDate),
    toDate: toIsoDate(toDate)
  });

  try {
    const trend = await api(`/api/admin/metrics/trends?${params.toString()}`, { auth: true });
    renderAdminTrends(trend);
  } catch (err) {
    elements.adminTrendSummary.innerHTML = `<div class="item muted">${err.message}</div>`;
    elements.adminTrendChart.innerHTML = '';
  }
}

function renderAdminMonitoring(monitoring) {
  const appInfo = monitoring.info?.app || {};
  const javaInfo = monitoring.info?.java || {};
  const metricsCount = monitoring.metrics?.names?.length || 0;

  elements.adminMonitoring.innerHTML = `
    <div class="monitor-card">
      <div class="label">Health</div>
      <div class="monitor-value">${monitoring.health?.status || 'UNKNOWN'}</div>
      <div class="monitor-copy">Overall actuator health endpoint.</div>
    </div>
    <div class="monitor-card">
      <div class="label">Readiness</div>
      <div class="monitor-value">${monitoring.readiness?.status || 'UNKNOWN'}</div>
      <div class="monitor-copy">Traffic acceptance probe for deploy/load balancer checks.</div>
    </div>
    <div class="monitor-card">
      <div class="label">App Stage</div>
      <div class="monitor-value">${appInfo.stage || '-'}</div>
      <div class="monitor-copy">${appInfo.frontend || 'Frontend unknown'}</div>
    </div>
    <div class="monitor-card">
      <div class="label">Metrics</div>
      <div class="monitor-value">${metricsCount}</div>
      <div class="monitor-copy">Actuator metric names currently exposed.</div>
    </div>
    <div class="monitor-card">
      <div class="label">Java</div>
      <div class="monitor-value">${javaInfo.version || '-'}</div>
      <div class="monitor-copy">${javaInfo.vendor || 'JVM vendor unavailable'}</div>
    </div>
    <div class="monitor-card">
      <div class="label">Prometheus</div>
      <div class="monitor-value">Enabled</div>
      <div class="monitor-copy">Scrape endpoint available at /actuator/prometheus.</div>
    </div>
  `;
}

async function loadAdminMonitoring() {
  if (!isAdmin()) return;
  try {
    const [health, readiness, info, metrics] = await Promise.all([
      api('/actuator/health'),
      api('/actuator/health/readiness'),
      api('/actuator/info'),
      api('/actuator/metrics', { auth: true })
    ]);
    renderAdminMonitoring({ health, readiness, info, metrics });
  } catch (err) {
    elements.adminMonitoring.innerHTML = `<div class="item muted">${err.message}</div>`;
  }
}

async function loadAdminDashboard() {
  if (!isAdmin()) return;
  await Promise.all([
    loadAdminMetrics(),
    loadAdminBookings(),
    loadAdminTrends(),
    loadAdminMonitoring()
  ]);
}

function setHiddenById(id, hidden) {
  document.getElementById(id)?.classList.toggle('hidden', hidden);
}

function showAdminLoginRequired() {
  if (elements.adminBookingsSummary) elements.adminBookingsSummary.textContent = 'Admin login required.';
  if (elements.adminBookings) elements.adminBookings.innerHTML = '<div class="item muted">Admin login required.</div>';
  if (elements.adminTrendSummary) elements.adminTrendSummary.innerHTML = '<div class="item muted">Admin login required.</div>';
  if (elements.adminTrendChart) elements.adminTrendChart.innerHTML = '';
  if (elements.adminMonitoring) elements.adminMonitoring.innerHTML = '<div class="item muted">Admin login required.</div>';
}

/** Runs on load and whenever NarayanAuth reports a login, logout or profile change. */
function updateAuthStatus() {
  const user = currentUser();
  const admin = user?.role === 'ADMIN';
  syncGuestPaymentOptions();
  ['admin-panel', 'admin-marriage-panel', 'admin-tourism-panel'].forEach(id => setHiddenById(id, !admin));
  loadMyBookings();
  if (admin) {
    loadAdminDashboard();
    loadAdminMarriageInquiries();
    loadAdminTourismInquiries();
  } else {
    showAdminLoginRequired();
  }
}

async function releasePendingLock() {
  if (!state.paymentDraft?.bookingId) return;
  try {
    if (state.paymentDraft.guestToken) {
      await api(`/api/guest/bookings/locks/${state.paymentDraft.bookingId}`, {
        method: 'DELETE',
        headers: { 'X-Guest-Token': state.paymentDraft.guestToken }
      });
      return;
    }
    await api(`/api/bookings/locks/${state.paymentDraft.bookingId}`, { method: 'DELETE', auth: true });
  } catch {
    // Best-effort unlock when leaving the payment step.
  }
}

function resetBookingFlow(options = {}) {
  stopSeatPolling();
  state.selectedSchedule = null;
  state.selectedSeat = null;
  state.seatData = null;
  state.pendingTraveller = null;
  state.paymentDraft = null;
  state.confirmation = null;
  elements.bookingForm.reset();
  hideTravellerStep();
  elements.paymentStatus.textContent = '';
  elements.bookingStatus.textContent = '';
  elements.paymentSummary.innerHTML = '<div><span>Status</span><strong>No pending booking</strong></div>';
  elements.confirmationCard.innerHTML = '';
  if (options.goToSearch !== false) {
    setFlowStep('search', 'Start by searching a route.');
  } else {
    updateJourneySummary();
  }
}

// Guest checkout: same lock -> checkout -> verify steps, on /api/guest/bookings. The lock call
// returns a guest token that stands in for the login; it is kept only in memory for this page.
async function handleGuestPayment(pending, passengers) {
  if (!state.paymentDraft) {
    const { booking, guestToken } = await api('/api/guest/bookings/locks', {
      method: 'POST',
      body: JSON.stringify({
        tripScheduleId: state.selectedSchedule.id,
        seatNumbers: [state.selectedSeat],
        contactPhone: pending.passengerPhone,
        contactEmail: pending.contactEmail || null,
        passengers,
        boardingStopId: pending.boardingStop?.id ?? null,
        droppingStopId: pending.droppingStop?.id ?? null
      })
    });
    const tokenHeader = { 'X-Guest-Token': guestToken };
    const checkout = await api(`/api/guest/bookings/locks/${booking.bookingId}/payments/checkout`, {
      method: 'POST',
      headers: tokenHeader
    });
    state.paymentDraft = {
      bookingId: booking.bookingId,
      guestToken,
      paymentSessionId: checkout.paymentSessionId,
      amount: checkout.amount,
      paymentGateway: checkout.paymentGateway
    };
    elements.paymentStatus.textContent = `Seat held. Amount to pay: ${formatAmount(checkout.amount)}.`;
    elements.paymentStatus.className = 'summary status-ok';
    return;
  }

  const response = await api(`/api/guest/bookings/locks/${state.paymentDraft.bookingId}/payments/verify`, {
    method: 'POST',
    headers: { 'X-Guest-Token': state.paymentDraft.guestToken },
    body: JSON.stringify({
      paymentSessionId: state.paymentDraft.paymentSessionId,
      gatewayPaymentReference: `mock-${Date.now()}`
    })
  });
  state.confirmation = response;
  state.pendingTraveller = null;
  state.paymentDraft = null;
  renderConfirmation(response);
  setFlowStep('confirmation', 'Payment received. Your booking is confirmed.');
  elements.bookingForm.reset();
  hideTravellerStep();
  if (state.selectedSchedule) await loadSeats(state.selectedSchedule.id, false, true);
}

async function handlePaymentAction() {
  const pending = state.pendingTraveller;
  if (!pending || !state.selectedSchedule || !state.selectedSeat) return;

  elements.paymentActionBtn.disabled = true;
  elements.paymentStatus.textContent = 'Processing...';
  elements.paymentStatus.className = 'summary';

  const passengers = [{
    name: pending.passengerName,
    age: pending.passengerAge,
    gender: pending.passengerGender
  }];
  const payload = {
    tripScheduleId: state.selectedSchedule.id,
    seatNumber: state.selectedSeat,
    passengerName: pending.passengerName,
    passengerPhone: pending.passengerPhone,
    paymentMode: pending.paymentMode,
    passengers,
    boardingStopId: pending.boardingStop?.id ?? null,
    droppingStopId: pending.droppingStop?.id ?? null
  };

  try {
    if (pending.isGuest) {
      await handleGuestPayment(pending, passengers);
      return;
    }

    if (pending.paymentMode === 'ONLINE' && !state.paymentDraft) {
      const lockedBooking = await api('/api/bookings/locks', {
        method: 'POST',
        body: JSON.stringify(payload),
        auth: true
      });
      const checkout = await api(`/api/bookings/locks/${lockedBooking.bookingId}/payments/checkout`, {
        method: 'POST',
        auth: true
      });
      state.paymentDraft = {
        bookingId: lockedBooking.bookingId,
        paymentSessionId: checkout.paymentSessionId,
        amount: checkout.amount,
        paymentGateway: checkout.paymentGateway
      };
      elements.paymentStatus.textContent = `Seat held. Amount to pay: ${formatAmount(checkout.amount)}.`;
      elements.paymentStatus.className = 'summary status-ok';
      refreshPaymentAction();
      updateJourneySummary();
      return;
    }

    if (pending.paymentMode === 'ONLINE' && state.paymentDraft) {
      const response = await api(`/api/bookings/locks/${state.paymentDraft.bookingId}/payments/verify`, {
        method: 'POST',
        body: JSON.stringify({
          paymentSessionId: state.paymentDraft.paymentSessionId,
          gatewayPaymentReference: `mock-${Date.now()}`
        }),
        auth: true
      });
      state.confirmation = response;
      state.pendingTraveller = null;
      state.paymentDraft = null;
      renderConfirmation(response);
      setFlowStep('confirmation', 'Online payment completed and booking confirmed.');
    } else {
      const response = await api('/api/bookings', {
        method: 'POST',
        body: JSON.stringify(payload),
        auth: true
      });
      state.confirmation = response;
      state.pendingTraveller = null;
      renderConfirmation(response);
      setFlowStep('confirmation', 'Booking confirmed with payment on board.');
    }

    elements.bookingForm.reset();
    hideTravellerStep();
    await loadMyBookings();
    if (isAdmin()) {
      await loadAdminDashboard();
    }
    if (state.selectedSchedule) {
      await loadSeats(state.selectedSchedule.id, false, true);
    }
  } catch (err) {
    elements.paymentStatus.textContent = err.message;
    elements.paymentStatus.className = 'summary status-err';
    if (err.code === BOOKING_CLOSED_CODE) {
      showBookingClosed();
      if (state.selectedSchedule) await loadSeats(state.selectedSchedule.id, false, true);
    }
  } finally {
    elements.paymentActionBtn.disabled = false;
    refreshPaymentAction();
    updateJourneySummary();
  }
}

if (window.NarayanAuth) {
  window.NarayanAuth.onChange(() => updateAuthStatus());
  // Free a held seat while the token still works, then start over.
  window.NarayanAuth.beforeLogout(async () => {
    await releasePendingLock();
    resetBookingFlow();
  });
}

if (elements.myBookingsStatus) {
  elements.myBookingsStatus.addEventListener('change', () => {
    loadMyBookings({ resetPage: true });
  });
}

if (elements.myBookingsRefresh) {
  elements.myBookingsRefresh.addEventListener('click', () => {
    loadMyBookings();
  });
}

if (elements.adminBookingsStatus) {
  elements.adminBookingsStatus.addEventListener('change', () => {
    loadAdminBookings({ resetPage: true });
  });
}

if (elements.adminBookingsRefresh) {
  elements.adminBookingsRefresh.addEventListener('click', () => {
    loadAdminBookings();
  });
}

if (elements.adminTrendRange) {
  elements.adminTrendRange.addEventListener('change', () => {
    loadAdminTrends();
  });
}

if (elements.adminTrendsRefresh) {
  elements.adminTrendsRefresh.addEventListener('click', () => {
    loadAdminTrends();
  });
}

if (elements.adminMonitorRefresh) {
  elements.adminMonitorRefresh.addEventListener('click', () => {
    loadAdminMonitoring();
  });
}

document.getElementById('admin-route-form').addEventListener('submit', async event => {
  event.preventDefault();
  try {
    const payload = {
      source: document.getElementById('admin-route-source').value.trim(),
      destination: document.getElementById('admin-route-destination').value.trim(),
      distanceKm: Number(document.getElementById('admin-route-distance').value)
    };
    await api('/api/admin/routes', { method: 'POST', body: JSON.stringify(payload), auth: true });
    elements.adminStatus.textContent = 'Route created successfully.';
    elements.adminStatus.className = 'summary status-ok';
    event.target.reset();
    await loadRoutes();
    await loadTourismRoutes();
    await loadAdminMetrics();
  } catch (err) {
    elements.adminStatus.textContent = err.message;
    elements.adminStatus.className = 'summary status-err';
  }
});

document.getElementById('admin-bus-form').addEventListener('submit', async event => {
  event.preventDefault();
  try {
    const payload = {
      busNumber: document.getElementById('admin-bus-number').value.trim(),
      busType: document.getElementById('admin-bus-type').value,
      totalSeats: Number(document.getElementById('admin-bus-seats').value)
    };
    await api('/api/admin/buses', { method: 'POST', body: JSON.stringify(payload), auth: true });
    elements.adminStatus.textContent = 'Bus created successfully.';
    elements.adminStatus.className = 'summary status-ok';
    event.target.reset();
    await loadAdminMetrics();
  } catch (err) {
    elements.adminStatus.textContent = err.message;
    elements.adminStatus.className = 'summary status-err';
  }
});

document.getElementById('admin-schedule-form').addEventListener('submit', async event => {
  event.preventDefault();
  try {
    const payload = {
      routeId: Number(document.getElementById('admin-sch-route-id').value),
      busId: Number(document.getElementById('admin-sch-bus-id').value),
      travelDate: document.getElementById('admin-sch-date').value,
      departureTime: `${document.getElementById('admin-sch-departure').value}:00`,
      arrivalTime: `${document.getElementById('admin-sch-arrival').value}:00`
    };
    await api('/api/admin/schedules', { method: 'POST', body: JSON.stringify(payload), auth: true });
    elements.adminStatus.textContent = 'Schedule created successfully. Fare was calculated from the route distance.';
    elements.adminStatus.className = 'summary status-ok';
    event.target.reset();
    await loadAdminMetrics();
  } catch (err) {
    elements.adminStatus.textContent = err.message;
    elements.adminStatus.className = 'summary status-err';
  }
});

elements.searchForm.addEventListener('submit', async event => {
  event.preventDefault();
  const source = document.getElementById('source').value.trim();
  const destination = document.getElementById('destination').value.trim();
  const date = elements.travelDate.value;
  state.lastSearch = { source, destination, date };
  updateJourneySummary();
  elements.searchStatus.textContent = 'Searching buses...';
  elements.searchStatus.className = 'summary';

  const params = new URLSearchParams();
  if (source) params.set('source', source);
  if (destination) params.set('destination', destination);
  if (date) params.set('date', date);

  let schedules = await loadSchedules(params.toString() ? `?${params.toString()}` : '');
  if (schedules === null) {
    elements.searchStatus.textContent = 'Could not search schedules. Please try again.';
    elements.searchStatus.className = 'summary status-err';
    return;
  }

  let statusText = `${schedules.length} bus(es) found.`;
  let statusClass = 'summary status-ok';

  if (schedules.length === 0 && date) {
    // Fall back to upcoming trips on this route (backend filters past dates and departed times).
    const fallbackParams = new URLSearchParams();
    if (source) fallbackParams.set('source', source);
    if (destination) fallbackParams.set('destination', destination);

    const fallback = await loadSchedules(fallbackParams.toString() ? `?${fallbackParams.toString()}` : '');
    if (fallback && fallback.length > 0) {
      schedules = fallback;
      const nextDate = fallback
        .map(schedule => schedule.travelDate)
        .filter(d => d >= date)
        .sort()[0] || fallback[0].travelDate;
      statusText = `No buses found for ${date}. Showing next available date ${nextDate}.`;
      statusClass = 'summary status-err';
    }
  }

  if (!schedules || schedules.length === 0) {
    elements.searchStatus.textContent = statusText;
    elements.searchStatus.className = statusClass;
    return;
  }

  elements.searchStatus.textContent = statusText;
  elements.searchStatus.className = statusClass;
  const headerLabel = (source && destination) ? `${source} → ${destination}`
    : source ? `From ${source}`
    : destination ? `To ${destination}`
    : 'All routes';
  elements.busListCopy.textContent = `${headerLabel} | ${schedules.length} option(s) available.`;
  setFlowStep('buses', 'Choose a bus to continue.');
});

elements.bookingForm.addEventListener('submit', async event => {
  event.preventDefault();
  if (!state.selectedSchedule || !state.selectedSeat) return;
  const phone = normalizeIndianMobile(document.getElementById('book-phone').value);
  const boarding = state.stops?.boarding || [];
  const dropping = state.stops?.dropping || [];
  const boardingStop = chosenStop('boarding-stop', boarding);
  const droppingStop = chosenStop('dropping-stop', dropping);
  const stopProblem = boarding.length && !boardingStop
    ? 'Choose a boarding point.'
    : dropping.length && !droppingStop ? 'Choose a dropping point.' : null;
  if (stopProblem) {
    elements.pointsStatus.textContent = stopProblem;
    elements.pointsStatus.className = 'summary status-err';
    return;
  }
  state.chosenStops = { boardingId: boardingStop?.id ?? null, droppingId: droppingStop?.id ?? null };
  if (!phone) {
    elements.pointsStatus.textContent = 'Enter a valid 10-digit Indian mobile number.';
    elements.pointsStatus.className = 'summary status-err';
    document.getElementById('book-phone').focus();
    return;
  }
  const isGuest = !getToken();
  state.pendingTraveller = {
    isGuest,
    passengerName: document.getElementById('book-name').value.trim(),
    passengerAge: Number(document.getElementById('book-age').value),
    passengerGender: document.getElementById('book-gender').value,
    passengerPhone: phone,
    contactEmail: document.getElementById('book-email').value.trim(),
    // The server refuses pay-on-board for guests; the select already disables it.
    paymentMode: isGuest ? 'ONLINE' : document.getElementById('book-payment').value,
    boardingStop,
    droppingStop
  };
  state.paymentDraft = null;
  state.confirmation = null;
  renderPaymentSummary();
  refreshPaymentAction();
  setFlowStep('payment', 'Review your trip and complete the booking.');
});

elements.paymentActionBtn.addEventListener('click', handlePaymentAction);

document.getElementById('seat-continue-btn').addEventListener('click', openPointsStep);

// Remember the stops as soon as they are picked, so "Back to seats" and back keeps them.
document.getElementById('view-points')?.addEventListener('change', event => {
  if (!state.chosenStops) return;
  const id = Number(event.target.value);
  if (event.target.name === 'boarding-stop') state.chosenStops.boardingId = id;
  if (event.target.name === 'dropping-stop') state.chosenStops.droppingId = id;
});

document.getElementById('back-to-seats-from-points').addEventListener('click', async () => {
  if (state.selectedSchedule) {
    await loadSeats(state.selectedSchedule.id, true, true);
  }
});

document.getElementById('back-to-search').addEventListener('click', () => {
  resetBookingFlow({ goToSearch: true });
});

document.getElementById('back-to-buses').addEventListener('click', () => {
  stopSeatPolling();
  setFlowStep('buses', 'Choose another bus if needed.');
});

document.getElementById('back-to-seats').addEventListener('click', async () => {
  if (state.pendingTraveller?.paymentMode === 'ONLINE' && state.paymentDraft?.bookingId) {
    await releasePendingLock();
    state.paymentDraft = null;
  }
  elements.paymentStatus.textContent = '';
  refreshPaymentAction();
  if (state.selectedSchedule) {
    await loadSeats(state.selectedSchedule.id, true, true);
    elements.bookingStatus.textContent = 'Back to seat selection.';
    elements.bookingStatus.className = 'summary status-ok';
  }
});

document.getElementById('book-another-btn').addEventListener('click', () => {
  resetBookingFlow();
});

elements.todayDateBtn.addEventListener('click', () => setJourneyDate(0));

elements.tomorrowDateBtn.addEventListener('click', () => setJourneyDate(1));

elements.travelDate.addEventListener('change', refreshJourneyDateUI);

elements.dateContent.addEventListener('click', () => {
  if (typeof elements.travelDate.showPicker === 'function') {
    elements.travelDate.showPicker();
    return;
  }
  elements.travelDate.focus();
});

// ── Tab Navigation ───────────────────────────────────────────────────────────

function switchMainTab(tabName) {
  document.querySelectorAll('.main-tab-btn').forEach(btn => {
    btn.classList.toggle('active', btn.dataset.tab === tabName);
  });
  ['bus', 'marriage', 'tourism'].forEach(tab => {
    document.getElementById(`tab-${tab}`)?.classList.toggle('hidden', tab !== tabName);
  });
  if (tabName === 'marriage' && isAdmin()) loadAdminMarriageInquiries();
  if (tabName === 'tourism'  && isAdmin()) loadAdminTourismInquiries();
}

document.querySelectorAll('.main-tab-btn').forEach(btn => {
  btn.addEventListener('click', () => switchMainTab(btn.dataset.tab));
});

// ── Marriage Booking ─────────────────────────────────────────────────────────

const MARRIAGE_MIN_RATE = 180;
const MARRIAGE_MAX_RATE = 250;
const MARRIAGE_MAX_KM   = 175;
const MARRIAGE_VALID_MONTHS = new Set([3, 4, 5, 6, 10, 11, 12]);

function marriageSeasonCheck(dateValue) {
  if (!dateValue) return false;
  const month = parseIsoDate(dateValue).getMonth() + 1;
  return MARRIAGE_VALID_MONTHS.has(month);
}

function renderMarriageCalcResult(km) {
  const result = document.getElementById('calc-result');
  if (!result) return;
  if (!km || km < 1 || km > MARRIAGE_MAX_KM) {
    result.classList.add('hidden');
    return;
  }
  document.getElementById('calc-min').textContent = `₹${(MARRIAGE_MIN_RATE * km).toLocaleString('en-IN')}`;
  document.getElementById('calc-max').textContent = `₹${(MARRIAGE_MAX_RATE * km).toLocaleString('en-IN')}`;
  result.classList.remove('hidden');
}

document.getElementById('calc-distance')?.addEventListener('input', event => {
  renderMarriageCalcResult(Number(event.target.value));
});

document.getElementById('mar-distance')?.addEventListener('input', event => {
  const km = Number(event.target.value);
  const calcDistance = document.getElementById('calc-distance');
  if (calcDistance) calcDistance.value = km || '';
  renderMarriageCalcResult(km);
});

function refreshMarriageDateMin() {
  const dateEl = document.getElementById('mar-date');
  if (dateEl) dateEl.min = toIsoDate(new Date());
}
refreshMarriageDateMin();
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) refreshMarriageDateMin();
});

document.getElementById('mar-date')?.addEventListener('change', event => {
  const hint = event.target.closest('label').querySelector('.field-hint');
  const ok = marriageSeasonCheck(event.target.value);
  if (hint) {
    hint.textContent = ok
      ? 'Date is within the available season.'
      : 'Must be in Mar–Jun or Oct–Dec';
    hint.style.color = ok ? 'var(--teal)' : 'var(--accent)';
  }
});

document.getElementById('marriage-inquiry-form')?.addEventListener('submit', async event => {
  event.preventDefault();
  const statusEl = document.getElementById('marriage-status');
  const dateValue = document.getElementById('mar-date').value;

  if (dateValue && dateValue < toIsoDate(new Date())) {
    statusEl.textContent = 'Wedding date cannot be in the past.';
    statusEl.className = 'summary status-err';
    return;
  }

  if (!marriageSeasonCheck(dateValue)) {
    statusEl.textContent = 'Wedding date must fall in March–June or October–December.';
    statusEl.className = 'summary status-err';
    return;
  }

  const distance = Number(document.getElementById('mar-distance').value);
  if (distance > MARRIAGE_MAX_KM) {
    statusEl.textContent = `Maximum distance is ${MARRIAGE_MAX_KM} km.`;
    statusEl.className = 'summary status-err';
    return;
  }

  const payload = {
    contactName:    document.getElementById('mar-name').value.trim(),
    contactPhone:   document.getElementById('mar-phone').value.trim(),
    pickupLocation: document.getElementById('mar-pickup').value.trim(),
    dropLocation:   document.getElementById('mar-drop').value.trim(),
    distanceKm:     distance,
    weddingDate:    dateValue,
    message:        document.getElementById('mar-message').value.trim() || null
  };

  statusEl.textContent = 'Submitting inquiry…';
  statusEl.className = 'summary';

  try {
    const res = await api('/api/marriage/inquiries', {
      method: 'POST',
      body: JSON.stringify(payload)
    });
    statusEl.textContent =
      `Inquiry #${res.id} submitted! We will call you on ${res.contactPhone} to confirm. ` +
      `Estimated fare: ₹${res.estimatedMinFare.toLocaleString('en-IN')} – ₹${res.estimatedMaxFare.toLocaleString('en-IN')} (negotiable).`;
    statusEl.className = 'summary status-ok';
    event.target.reset();
    document.getElementById('calc-result')?.classList.add('hidden');
    if (isAdmin()) loadAdminMarriageInquiries();
  } catch (err) {
    statusEl.textContent = err.message;
    statusEl.className = 'summary status-err';
  }
});

function renderAdminMarriageInquiries(inquiries) {
  const listEl = document.getElementById('admin-marriage-list');
  if (!inquiries.length) {
    listEl.innerHTML = '<div class="item muted">No marriage inquiries yet.</div>';
    return;
  }
  listEl.innerHTML = inquiries.map(inq => `
    <div class="item">
      <div class="row">
        <strong>${e(inq.pickupLocation)} → ${e(inq.dropLocation)}</strong>
        <span class="info-pill marriage-pill">${e(inq.status)}</span>
      </div>
      <div class="row muted">
        <span>${e(inq.contactName)} | ${e(inq.contactPhone)}</span>
        <span>${e(inq.distanceKm)} km | Wedding ${formatDisplayDate(inq.weddingDate)}</span>
      </div>
      <div class="row muted">
        <span>₹${Number(inq.estimatedMinFare).toLocaleString('en-IN')} – ₹${Number(inq.estimatedMaxFare).toLocaleString('en-IN')} (negotiable)</span>
        <span>Received ${formatDateTime(inq.createdAt)}</span>
      </div>
      ${inq.message ? `<div class="row muted"><span class="marriage-msg">"${e(inq.message)}"</span></div>` : ''}
    </div>
  `).join('');
}

async function loadAdminMarriageInquiries() {
  if (!isAdmin() || !document.getElementById('admin-marriage-list')) return;
  try {
    const data = await api('/api/admin/marriage/inquiries', { auth: true });
    renderAdminMarriageInquiries(data);
  } catch (err) {
    document.getElementById('admin-marriage-list').innerHTML =
      `<div class="item muted">${err.message}</div>`;
  }
}

document.getElementById('admin-marriage-refresh')?.addEventListener('click', () => {
  loadAdminMarriageInquiries();
});

// ── Tourism Booking ───────────────────────────────────────────────────────────

const TOURISM_RATE_PER_KM = 5;
const TOURISM_MAX_GROUP = 36;
// Bookable from today for this many days, today included (server enforces the same window).
const TOURISM_BOOKING_WINDOW_DAYS = 45;
const TOURISM_CIRCUITS = {
  'Bodh Gaya': 125,
  'Rajgir':    100,
  'Nalanda':    95,
  'Vaishali':   60,
  'Pawapuri':   95
};

function tourismFare(km) {
  return TOURISM_RATE_PER_KM * km;
}

function rupees(amount) {
  return `₹${amount.toLocaleString('en-IN')}`;
}

function addDays(date, days) {
  const next = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  next.setDate(next.getDate() + days);
  return next;
}

/** Today and the last bookable day, as yyyy-mm-dd, worked out fresh each time. */
function tourismDateWindow() {
  const today = new Date();
  return {
    min: toIsoDate(today),
    max: toIsoDate(addDays(today, TOURISM_BOOKING_WINDOW_DAYS - 1))
  };
}

/** Why a date can't be booked, or '' when it can. */
function tourismDateProblem(isoDate) {
  if (!isoDate) return 'Please choose a travel date.';
  const { min, max } = tourismDateWindow();
  if (isoDate < min) return 'Travel date cannot be in the past.';
  if (isoDate > max) return `Trips can be booked up to ${TOURISM_BOOKING_WINDOW_DAYS} days ahead (last date: ${formatDisplayDate(max)}).`;
  return '';
}

function refreshTourismDateBounds() {
  const dateEl = document.getElementById('tour-date');
  const hintEl = document.getElementById('tour-date-hint');
  if (!dateEl) return;
  const { min, max } = tourismDateWindow();
  dateEl.min = min;
  dateEl.max = max;

  const problem = dateEl.value ? tourismDateProblem(dateEl.value) : '';
  dateEl.setCustomValidity(problem);
  dateEl.classList.toggle('tour-invalid', Boolean(problem));
  if (hintEl) {
    hintEl.textContent = problem || `Bookable ${formatDisplayDate(min)} to ${formatDisplayDate(max)}.`;
    hintEl.classList.toggle('is-error', Boolean(problem));
  }

  document.querySelectorAll('.tour-chip').forEach(chip => {
    const iso = tourismChipDate(chip);
    chip.disabled = !iso || iso < min || iso > max;
    chip.classList.toggle('active', Boolean(iso) && iso === dateEl.value);
  });
}

function tourismChipDate(chip) {
  const today = new Date();
  if (chip.dataset.dateOffset !== undefined) {
    return toIsoDate(addDays(today, Number(chip.dataset.dateOffset)));
  }
  // Saturday on or after tomorrow ("this"), or the one a week after it ("next").
  const tomorrow = addDays(today, 1);
  const untilSaturday = (6 - tomorrow.getDay() + 7) % 7;
  const saturday = addDays(tomorrow, untilSaturday + (chip.dataset.dateWeekend === 'next' ? 7 : 0));
  return toIsoDate(saturday);
}

function tourismGroupSize() {
  const value = Number(document.getElementById('tour-group')?.value);
  return Number.isInteger(value) ? value : 0;
}

function updateTourismSummary() {
  const circuit = document.getElementById('tour-circuit')?.value || '';
  const date    = document.getElementById('tour-date')?.value || '';
  const km      = TOURISM_CIRCUITS[circuit] || 0;
  const group   = tourismGroupSize();
  const perSeat = tourismFare(km);
  const groupOk = group >= 1 && group <= TOURISM_MAX_GROUP;

  const set = (id, text) => { const el = document.getElementById(id); if (el) el.textContent = text; };
  set('tour-sum-circuit', circuit || 'Not selected');
  set('tour-sum-km', km ? `${km} km from Patna` : '–');
  set('tour-sum-date', date && !tourismDateProblem(date) ? `${formatDisplayDate(date)} ${journeyHint(date)}` : 'Not selected');
  set('tour-sum-group', groupOk ? `${group} ${group === 1 ? 'passenger' : 'passengers'}` : '–');
  set('tour-sum-fare', km ? rupees(perSeat) : '–');
  set('tour-sum-total', km && groupOk ? rupees(perSeat * group) : '–');

  document.querySelectorAll('.circuit-card').forEach(card => {
    const selected = card.dataset.circuit === circuit;
    card.classList.toggle('selected', selected);
    const btn = card.querySelector('.circuit-select-btn');
    if (btn) {
      btn.setAttribute('aria-pressed', String(selected));
      btn.textContent = selected ? 'Selected ✓' : 'Select';
    }
  });
}

function selectTourismCircuit(circuit) {
  const sel = document.getElementById('tour-circuit');
  if (!sel || !(circuit in TOURISM_CIRCUITS)) return;
  sel.value = circuit;
  updateTourismSummary();
  document.getElementById('tourism-inquiry-form')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
}

document.querySelectorAll('.circuit-card').forEach(card => {
  card.addEventListener('click', () => selectTourismCircuit(card.dataset.circuit));
});

document.getElementById('tour-circuit')?.addEventListener('change', updateTourismSummary);

document.getElementById('tour-date')?.addEventListener('change', () => {
  refreshTourismDateBounds();
  updateTourismSummary();
});

document.querySelectorAll('.tour-chip').forEach(chip => {
  chip.addEventListener('click', () => {
    const dateEl = document.getElementById('tour-date');
    const iso = tourismChipDate(chip);
    if (!dateEl || tourismDateProblem(iso)) return;
    dateEl.value = iso;
    refreshTourismDateBounds();
    updateTourismSummary();
  });
});

document.querySelectorAll('.tour-step-btn').forEach(btn => {
  btn.addEventListener('click', () => {
    const groupEl = document.getElementById('tour-group');
    const next = Math.min(TOURISM_MAX_GROUP, Math.max(1, (tourismGroupSize() || 0) + Number(btn.dataset.step)));
    groupEl.value = String(next);
    updateTourismSummary();
  });
});

document.getElementById('tour-group')?.addEventListener('input', updateTourismSummary);

// Only digits in the mobile field.
document.getElementById('tour-phone')?.addEventListener('input', event => {
  event.target.value = event.target.value.replace(/\D/g, '').slice(0, 10);
});

// The window moves at midnight, and the tab may stay open for days: refresh on return.
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) refreshTourismDateBounds();
});

document.getElementById('tourism-inquiry-form')?.addEventListener('submit', async event => {
  event.preventDefault();
  const statusEl = document.getElementById('tourism-status');
  const fail = message => {
    statusEl.textContent = message;
    statusEl.className = 'summary status-err';
  };

  refreshTourismDateBounds();
  const circuit   = document.getElementById('tour-circuit').value;
  const dateValue = document.getElementById('tour-date').value;
  const group     = tourismGroupSize();
  const name      = document.getElementById('tour-name').value.trim();
  const phone     = document.getElementById('tour-phone').value.trim();

  if (!TOURISM_CIRCUITS[circuit]) return fail('Please choose a destination.');
  const dateProblem = tourismDateProblem(dateValue);
  if (dateProblem) return fail(dateProblem);
  if (group < 1 || group > TOURISM_MAX_GROUP) return fail(`Passengers must be between 1 and ${TOURISM_MAX_GROUP}.`);
  if (!name) return fail('Please enter your name.');
  if (!/^\d{10}$/.test(phone)) return fail('Please enter a 10-digit mobile number.');

  const payload = {
    contactName:  name,
    contactPhone: phone,
    circuit,
    distanceKm:   TOURISM_CIRCUITS[circuit],
    travelDate:   dateValue,
    groupSize:    group,
    message:      document.getElementById('tour-message').value.trim() || null
  };

  const submitBtn = event.target.querySelector('button[type="submit"]');
  submitBtn.disabled = true;
  statusEl.textContent = 'Sending your request…';
  statusEl.className = 'summary';

  try {
    const res = await api('/api/tourism/inquiries', {
      method: 'POST',
      body: JSON.stringify(payload)
    });
    const fare = Number(res.estimatedFare);
    statusEl.textContent =
      `Request #${res.id} received: ${res.circuit} on ${formatDisplayDate(res.travelDate)}, ` +
      `${res.groupSize} pax, est. ${rupees(fare * res.groupSize)}. We will call ${res.contactPhone} to confirm.`;
    statusEl.className = 'summary status-ok';
    event.target.reset();
    document.getElementById('tour-group').value = '1';
    refreshTourismDateBounds();
    updateTourismSummary();
    if (isAdmin()) loadAdminTourismInquiries();
  } catch (err) {
    fail(err.message);
  } finally {
    submitBtn.disabled = false;
  }
});

refreshTourismDateBounds();
updateTourismSummary();

// ── Tourism destination guide (history + places to visit) ─────────────────────
// Pictures are original illustrations (artistic impressions, not photographs) drawn by
// tools/tourism_art.py and served from /img/tourism/.

function tourArt(name) {
  return { src: `/img/tourism/${name}.svg` };
}

const TOURISM_GUIDE = {
  'Bodh Gaya': {
    tagline: 'Where the Buddha attained enlightenment',
    hero: tourArt('bodh-gaya-hero'),
    heroAlt: 'The Mahabodhi Temple tower at Bodh Gaya',
    history: [
      'Around 2,500 years ago, Prince Siddhartha Gautama meditated under a pipal tree beside the Niranjana (Falgu) river here and attained enlightenment, becoming the Buddha. Bodh Gaya is the holiest of the four great Buddhist pilgrimage sites.',
      'Emperor Ashoka built the first shrine at the spot in the 3rd century BCE. The present brick temple dates largely from the 5th–6th centuries CE and was restored in the 19th century. Buddhists from across Asia have since built monasteries around it, each in its own national style.'
    ],
    timeline: [
      ['c. 5th century BCE', 'Siddhartha attains enlightenment'],
      ['3rd century BCE', 'Emperor Ashoka builds the first shrine'],
      ['5th–6th century CE', 'The present Mahabodhi Temple takes shape'],
      ['2002', 'Mahabodhi Temple named a UNESCO World Heritage Site']
    ],
    places: [
      { name: 'Mahabodhi Temple & Bodhi Tree', text: 'The great temple tower, the Bodhi Tree (a descendant of the original) and the Vajrasana, the stone seat marking where the Buddha sat.',
        photo: tourArt('bodh-gaya-mahabodhi') },
      { name: 'Great Buddha Statue', text: 'An 80-foot statue of the seated Buddha in meditation, unveiled in 1989 and one of the largest in India.',
        photo: tourArt('bodh-gaya-great-buddha') },
      { name: 'Royal Thai Monastery', text: 'A Thai-style temple with a sweeping golden roof, among the best known of Bodh Gaya\'s international monasteries.',
        photo: tourArt('bodh-gaya-thai-monastery') },
      { name: 'Sujata Garh', text: 'A stupa across the river honouring Sujata, the village woman who offered the Buddha a bowl of rice-milk before his enlightenment.',
        photo: tourArt('bodh-gaya-sujata-garh') }
    ],
    alsoNearby: ['Archaeological Museum', 'Animesh Lochana Chaitya', 'Muchalinda Lake']
  },

  'Rajgir': {
    tagline: 'First capital of the Magadha empire',
    hero: tourArt('rajgir-hero'),
    heroAlt: 'The white Vishwa Shanti Stupa on Ratnagiri hill, Rajgir',
    history: [
      'Rajgir, the ancient Rajagriha ("house of the king"), was the first capital of Magadha under kings Bimbisara and Ajatashatru in the 6th–5th centuries BCE. Ringed by five hills and a massive stone wall, it was one of the most powerful cities of ancient India.',
      'The Buddha spent many rainy seasons here and preached on Gridhrakuta, the Vulture Peak. Soon after his passing, the First Buddhist Council met at the Saptaparni Cave to gather his teachings. Lord Mahavira also spent many monsoons in Rajgir, so the town is sacred to Jains too.'
    ],
    timeline: [
      ['6th century BCE', 'Capital of Magadha under King Bimbisara'],
      ['5th century BCE', 'First Buddhist Council at the Saptaparni Cave'],
      ['5th century BCE', 'Capital moves to Pataliputra (today\'s Patna)'],
      ['1969', 'Vishwa Shanti Stupa built on Ratnagiri hill']
    ],
    places: [
      { name: 'Gridhrakuta (Vulture Peak)', text: 'The hilltop where the Buddha gave many of his sermons, named for rocks shaped like a vulture\'s beak.',
        photo: tourArt('rajgir-vulture-peak') },
      { name: 'Saptaparni Cave', text: 'Hillside cave where the First Buddhist Council was held after the Buddha\'s death.',
        photo: tourArt('rajgir-saptaparni-cave') },
      { name: 'Venu Van (Bamboo Grove)', text: 'The bamboo grove King Bimbisara gave to the Buddha, the first monastery offered to him.',
        photo: tourArt('rajgir-venu-van') },
      { name: 'Cyclopean Wall', text: 'Remains of the huge dry-stone wall that once encircled the city, among the oldest stone structures in India.',
        photo: tourArt('rajgir-cyclopean-wall') }
    ],
    alsoNearby: ['Vishwa Shanti Stupa & ropeway', 'Brahmakund hot springs', 'Bimbisara\'s Jail', 'Ghora Katora Lake']
  },

  'Nalanda': {
    tagline: 'One of the world\'s first great universities',
    hero: tourArt('nalanda-hero'),
    heroAlt: 'Temple No. 3 at the ruins of Nalanda Mahavihara',
    history: [
      'Nalanda Mahavihara was founded in the 5th century CE under the Gupta kings and grew into one of the world\'s first residential universities. Thousands of monks and students lived here, studying Buddhist philosophy, logic, grammar, medicine and mathematics.',
      'Scholars travelled from China, Korea, Tibet and Central Asia to learn here; the Chinese pilgrim Xuanzang studied and taught at Nalanda in the 7th century. Supported by King Harsha and the Pala kings, it flourished for some 700 years until it was sacked around 1200 CE. Its ruins became a UNESCO World Heritage Site in 2016.'
    ],
    timeline: [
      ['5th century CE', 'Founded under the Gupta kings'],
      ['7th century CE', 'Xuanzang studies and teaches at Nalanda'],
      ['c. 1200 CE', 'The university is sacked and abandoned'],
      ['2016', 'Ruins named a UNESCO World Heritage Site']
    ],
    places: [
      { name: 'Nalanda Mahavihara ruins', text: 'Red-brick monasteries, lecture halls and temples spread across the excavated campus, including the tall Temple No. 3.',
        photo: tourArt('nalanda-ruins') },
      { name: 'Nalanda Archaeological Museum', text: 'Stone and bronze sculptures, seals and coins found during the excavations.',
        photo: tourArt('nalanda-museum') },
      { name: 'Xuanzang Memorial Hall', text: 'A Chinese-style memorial honouring the 7th-century pilgrim and scholar who studied at Nalanda.',
        photo: tourArt('nalanda-xuanzang-hall') }
    ],
    alsoNearby: ['Nava Nalanda Mahavihara', 'Nalanda Multimedia Museum', 'Kundalpur Jain temple']
  },

  'Vaishali': {
    tagline: 'One of the world\'s earliest republics',
    hero: tourArt('vaishali-hero'),
    heroAlt: 'The Vishwa Shanti Stupa at Vaishali',
    history: [
      'Around the 6th century BCE, Vaishali was the capital of the Licchavis and the Vajji confederacy, often called one of the world\'s earliest republics: the city was governed by an assembly of elected representatives rather than a king.',
      'Lord Mahavira, the 24th Jain Tirthankara, was born nearby at Kundagram. The Buddha visited Vaishali many times and announced his coming parinirvana here, and about a century after his death the Second Buddhist Council met in the city. Emperor Ashoka later raised a lion pillar here.'
    ],
    timeline: [
      ['6th century BCE', 'Capital of the Licchavi republic'],
      ['c. 599 BCE', 'Birth of Lord Mahavira nearby (traditional date)'],
      ['4th century BCE', 'Second Buddhist Council held at Vaishali'],
      ['3rd century BCE', 'Emperor Ashoka erects the lion pillar']
    ],
    places: [
      { name: 'Ashokan Pillar, Kolhua', text: 'A polished sandstone pillar crowned by a single lion, standing beside a brick stupa.',
        photo: tourArt('vaishali-ashokan-pillar') },
      { name: 'Relic Stupa', text: 'Where the Licchavis enshrined their share of the Buddha\'s relics.',
        photo: tourArt('vaishali-relic-stupa') },
      { name: 'Abhishek Pushkarini', text: 'The coronation tank whose water anointed elected Licchavi representatives.',
        photo: tourArt('vaishali-abhishek-pushkarini') },
      { name: 'Raja Vishal ka Garh', text: 'A large ancient mound, traditionally believed to be the remains of the Licchavi assembly hall.',
        photo: tourArt('vaishali-raja-vishal-garh') }
    ],
    alsoNearby: ['Vishwa Shanti Stupa', 'Vaishali Museum', 'Kundalpur (Mahavira\'s birthplace)']
  },

  'Pawapuri': {
    tagline: 'Where Lord Mahavira attained nirvana',
    hero: tourArt('pawapuri-hero'),
    heroAlt: 'The white marble Jal Mandir in its lotus lake at Pawapuri',
    history: [
      'Pawapuri (ancient Pava, also called Apapuri) is one of the holiest places for Jains. Lord Mahavira, the 24th Tirthankara, gave his last sermon and attained nirvana (moksha) here, traditionally dated to 527 BCE.',
      'Tradition says so many devotees took soil from the site of his cremation that a great pit formed, which filled with water and became the lotus lake around the Jal Mandir. Jains mark Mahavira\'s nirvana at Diwali, when Pawapuri fills with pilgrims.'
    ],
    timeline: [
      ['527 BCE', 'Mahavira\'s nirvana (traditional date)'],
      ['Every Diwali', 'Nirvana festival draws pilgrims from across India']
    ],
    places: [
      { name: 'Jal Mandir', text: 'A white marble temple in the middle of a lotus lake, reached by a long stone causeway, marking the site of Mahavira\'s cremation.',
        photo: tourArt('pawapuri-jal-mandir') },
      { name: 'Samosaran Temple', text: 'A temple marking the place where Mahavira delivered his final sermon.',
        photo: tourArt('pawapuri-samosaran') },
      { name: 'Gaon Mandir', text: 'The village temple, believed to mark the place where Mahavira attained nirvana.',
        photo: tourArt('pawapuri-gaon-mandir') }
    ],
    alsoNearby: ['Nalanda', 'Rajgir']
  }
};

const tourGuideDialog = document.getElementById('tour-guide-dialog');
let tourGuideCircuit = '';

function renderTourGuide(circuit) {
  const guide = TOURISM_GUIDE[circuit];
  const km = TOURISM_CIRCUITS[circuit];
  if (!guide || !tourGuideDialog) return false;
  tourGuideCircuit = circuit;

  const heroImg = document.getElementById('tour-guide-hero-img');
  heroImg.src = guide.hero.src;
  heroImg.alt = guide.heroAlt;
  document.getElementById('tour-guide-title').textContent = circuit;
  document.getElementById('tour-guide-tagline').textContent = guide.tagline;
  document.getElementById('tour-guide-meta').textContent =
    `${km} km from Patna · AC coach · ${rupees(tourismFare(km))} per seat`;

  document.getElementById('tour-guide-panel-history').innerHTML = `
    ${guide.history.map(para => `<p>${e(para)}</p>`).join('')}
    <h4>Timeline</h4>
    <ol class="tour-timeline">
      ${guide.timeline.map(([when, what]) => `<li><span>${e(when)}</span>${e(what)}</li>`).join('')}
    </ol>`;

  document.getElementById('tour-guide-panel-places').innerHTML = `
    <div class="tour-places">
      ${guide.places.map(place => `
        <article class="tour-place">
          ${place.photo
            ? `<img src="${place.photo.src}" alt="${e(place.name)}" loading="lazy" width="480" height="320" />`
            : `<div class="tour-place-icon" aria-hidden="true">${place.icon || '📍'}</div>`}
          <div>
            <h4>${e(place.name)}</h4>
            <p>${e(place.text)}</p>
          </div>
        </article>`).join('')}
    </div>
    ${guide.alsoNearby?.length ? `
      <p class="tour-nearby-label">Also worth a visit</p>
      <div class="tour-nearby">${guide.alsoNearby.map(n => `<span>${e(n)}</span>`).join('')}</div>` : ''}`;

  document.getElementById('tour-guide-credits').textContent =
    'Illustrations are artistic impressions of each site.';

  document.getElementById('tour-guide-book').textContent = `Book a trip to ${circuit}`;
  return true;
}

function showTourGuideTab(name) {
  document.querySelectorAll('[data-guide-tab]').forEach(tab => {
    const active = tab.dataset.guideTab === name;
    tab.setAttribute('aria-selected', String(active));
    tab.tabIndex = active ? 0 : -1;
    document.getElementById(tab.getAttribute('aria-controls')).hidden = !active;
  });
}

function openTourGuide(circuit, tab = 'history') {
  if (!renderTourGuide(circuit)) return;
  showTourGuideTab(tab);
  tourGuideDialog.querySelector('.tour-guide-inner').scrollTop = 0;
  if (typeof tourGuideDialog.showModal === 'function') tourGuideDialog.showModal();
  else tourGuideDialog.setAttribute('open', '');
}

function closeTourGuide() {
  if (typeof tourGuideDialog?.close === 'function') tourGuideDialog.close();
  else tourGuideDialog?.removeAttribute('open');
}

document.querySelectorAll('.circuit-guide-btn').forEach(btn => {
  btn.addEventListener('click', event => {
    event.stopPropagation(); // don't also select the card for booking
    openTourGuide(btn.dataset.guide);
  });
});

document.querySelectorAll('[data-guide-tab]').forEach(tab => {
  tab.addEventListener('click', () => showTourGuideTab(tab.dataset.guideTab));
  tab.addEventListener('keydown', event => {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return;
    const next = tab.dataset.guideTab === 'history' ? 'places' : 'history';
    showTourGuideTab(next);
    document.querySelector(`[data-guide-tab="${next}"]`).focus();
  });
});

tourGuideDialog?.querySelector('.tour-guide-close')?.addEventListener('click', closeTourGuide);

// Click on the dimmed backdrop (outside the content box) closes the dialog.
tourGuideDialog?.addEventListener('click', event => {
  if (event.target === tourGuideDialog) closeTourGuide();
});

document.getElementById('tour-guide-book')?.addEventListener('click', () => {
  const circuit = tourGuideCircuit;
  closeTourGuide();
  selectTourismCircuit(circuit);
});

function renderAdminTourismInquiries(inquiries) {
  const listEl = document.getElementById('admin-tourism-list');
  if (!inquiries.length) {
    listEl.innerHTML = '<div class="item muted">No tourism inquiries yet.</div>';
    return;
  }
  listEl.innerHTML = inquiries.map(inq => `
    <div class="item">
      <div class="row">
        <strong>${e(inq.circuit)}</strong>
        <span class="info-pill tourism-pill">${e(inq.status)}</span>
      </div>
      <div class="row muted">
        <span>${e(inq.contactName)} | ${e(inq.contactPhone)}</span>
        <span>${e(inq.distanceKm)} km | ${e(inq.groupSize)} pax | ${formatDisplayDate(inq.travelDate)}</span>
      </div>
      <div class="row muted">
        <span>₹${Number(inq.estimatedFare).toLocaleString('en-IN')}/seat — Est. total ₹${(Number(inq.estimatedFare) * inq.groupSize).toLocaleString('en-IN')}</span>
        <span>Received ${formatDateTime(inq.createdAt)}</span>
      </div>
      ${inq.message ? `<div class="row muted"><span class="tourism-msg">"${e(inq.message)}"</span></div>` : ''}
    </div>
  `).join('');
}

async function loadAdminTourismInquiries() {
  if (!isAdmin() || !document.getElementById('admin-tourism-list')) return;
  try {
    const data = await api('/api/admin/tourism/inquiries', { auth: true });
    renderAdminTourismInquiries(data);
  } catch (err) {
    const el = document.getElementById('admin-tourism-list');
    if (el) el.innerHTML = `<div class="item muted">${err.message}</div>`;
  }
}

document.getElementById('admin-tourism-refresh')?.addEventListener('click', () => {
  loadAdminTourismInquiries();
});

// ── Boot ──────────────────────────────────────────────────────────────────────

if (!elements.travelDate.value) {
  setJourneyDate(0);
} else {
  refreshJourneyDateUI();
}

renderPaymentSummary();
refreshPaymentAction();
updateJourneySummary();
updateAuthStatus();
loadRoutes();
loadTourismRoutes();
setFlowStep('search', 'Start by searching a route.');
