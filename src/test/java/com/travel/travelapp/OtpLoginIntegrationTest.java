package com.travel.travelapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.travel.travelapp.entity.AppUser;
import com.travel.travelapp.entity.TripSchedule;
import com.travel.travelapp.entity.UserRole;
import com.travel.travelapp.repository.TripScheduleRepository;
import com.travel.travelapp.repository.UserRepository;
import com.travel.travelapp.service.GoogleIdentityService;
import com.travel.travelapp.support.CapturingOtpSender;
import com.travel.travelapp.support.CountingPasswordEncoder;
import com.travel.travelapp.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:otplogin;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(OtpLoginIntegrationTest.TestBeans.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OtpLoginIntegrationTest {

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.now());
        }

        @Bean
        @Primary
        CapturingOtpSender capturingOtpSender() {
            return new CapturingOtpSender();
        }

        @Bean
        @Primary
        CountingPasswordEncoder countingPasswordEncoder() {
            return new CountingPasswordEncoder();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private CapturingOtpSender sender;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TripScheduleRepository tripScheduleRepository;

    @Autowired
    private CountingPasswordEncoder passwordEncoder;

    @MockitoBean
    private GoogleIdentityService googleIdentityService;

    private static final AtomicInteger IP_COUNTER = new AtomicInteger();

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void requestThenVerifyCreatesCustomerAndReturnsJwt() throws Exception {
        String email = unique("new") + "@example.com";
        String ip = uniqueIp();

        JsonNode challenge = requestCode(email, ip)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.maskedDestination").value("n***@example.com"))
                .andExpect(jsonPath("$.expiresInSeconds").value(300))
                .andExpect(jsonPath("$.resendAfterSeconds").value(30))
                .andReturn().getResponse().getContentAsString().transform(this::json);

        JsonNode auth = verify(challenge.get("challengeId").asText(), sender.lastCodeFor(email), ip)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.newUser").value(true))
                .andExpect(jsonPath("$.name").value(email.substring(0, email.indexOf('@'))))
                .andReturn().getResponse().getContentAsString().transform(this::json);

        AppUser user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(user.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(user.getEmailVerified()).isTrue();
        assertThat(user.getId()).isEqualTo(auth.get("userId").asLong());

        // "What should we call you?" step.
        mockMvc.perform(patch("/api/auth/profile")
                        .header("Authorization", "Bearer " + auth.get("token").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "  Asha   Verma "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Asha Verma"))
                .andExpect(jsonPath("$.token").isNotEmpty());
        assertThat(userRepository.findByEmailIgnoreCase(email).orElseThrow().getName()).isEqualTo("Asha Verma");
    }

    @Test
    void codeLoginTakesOverAnUnverifiedAccountAndKillsItsOldPassword() throws Exception {
        // An account made with the old password sign-up, possibly by someone who doesn't own the mailbox.
        String email = unique("pwd") + "@example.com";
        AppUser legacy = createAccount(email, "AttackerPass1", UserRole.CUSTOMER, false);
        assertThat(passwordEncoder.matches("AttackerPass1", legacy.getPasswordHash())).isTrue();

        String ip = uniqueIp();
        String challengeId = challengeIdFrom(requestCode(email.toUpperCase(), ip).andExpect(status().isAccepted()));
        verify(challengeId, sender.lastCodeFor(email), ip)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(legacy.getId()))
                .andExpect(jsonPath("$.name").value("Ravi Kumar"))
                .andExpect(jsonPath("$.newUser").value(false));

        AppUser after = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(after.getEmailVerified()).isTrue();
        assertThat(passwordEncoder.matches("AttackerPass1", after.getPasswordHash())).isFalse();
        login(email, "AttackerPass1", uniqueIp())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
    }

    @Test
    void googleSignInAlsoKillsThePasswordOfAnUnverifiedAccount() throws Exception {
        String email = unique("gis") + "@example.com";
        AppUser legacy = createAccount(email, "AttackerPass1", UserRole.CUSTOMER, false);
        String credential = "test-credential-" + UUID.randomUUID();
        when(googleIdentityService.verifyCredential(credential))
                .thenReturn(new GoogleIdentityService.GoogleProfile("google-" + UUID.randomUUID(), email, "Ravi Kumar"));

        mockMvc.perform(post("/api/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", credential))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(legacy.getId()));

        AppUser after = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(after.getEmailVerified()).isTrue();
        assertThat(passwordEncoder.matches("AttackerPass1", after.getPasswordHash())).isFalse();
    }

    @Test
    void googleSignInRefusesAdminAccountsAndLeavesThemUntouched() throws Exception {
        String email = unique("gisadmin") + "@example.com";
        createAccount(email, "AdminPass123", UserRole.ADMIN, true);
        String credential = "test-credential-" + UUID.randomUUID();
        when(googleIdentityService.verifyCredential(credential))
                .thenReturn(new GoogleIdentityService.GoogleProfile("google-" + UUID.randomUUID(), email, "Admin"));

        mockMvc.perform(post("/api/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("credential", credential))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Admin accounts sign in on the admin console"))
                .andExpect(jsonPath("$.token").doesNotExist());

        AppUser after = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(after.getGoogleId()).isNull();
        login(email, "AdminPass123", uniqueIp()).andExpect(status().isOk());
    }

    @Test
    void passwordSignUpIsGone() throws Exception {
        String email = unique("signup") + "@example.com";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("name", "Ravi Kumar", "email", email, "password", "Secret123"))))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.error").value("Sign up with an email code instead"));
        assertThat(userRepository.findByEmailIgnoreCase(email)).isEmpty();
    }

    @Test
    void customerPasswordLoginFailsLikeAWrongPassword() throws Exception {
        String email = unique("cust") + "@example.com";
        createAccount(email, "Secret123", UserRole.CUSTOMER, true);

        login(email, "Secret123", uniqueIp())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));
        login(unique("nobody") + "@example.com", "Secret123", uniqueIp())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid email or password"));

        // It still counts against the attempt limit.
        String ip = uniqueIp();
        for (int i = 0; i < 5; i++) {
            login(email, "Secret123", ip).andExpect(status().isUnauthorized());
        }
        login(email, "Secret123", ip).andExpect(status().isTooManyRequests());
    }

    @Test
    void knownAndUnknownEmailsGetTheSameResponse() throws Exception {
        String known = unique("known") + "@example.com";
        createAccount(known, "Secret123", UserRole.CUSTOMER, true);
        String unknown = unique("known") + "@example.com";
        String ip = uniqueIp();

        JsonNode a = json(requestCode(known, ip).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
        JsonNode b = json(requestCode(unknown, ip).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());

        assertThat(fieldNames(a)).isEqualTo(fieldNames(b));
        assertThat(a.get("maskedDestination").asText()).isEqualTo(b.get("maskedDestination").asText()).isEqualTo("k***@example.com");
        assertThat(a.get("expiresInSeconds")).isEqualTo(b.get("expiresInSeconds"));
        assertThat(a.get("resendAfterSeconds")).isEqualTo(b.get("resendAfterSeconds"));
        assertThat(sender.sentCount(known)).isEqualTo(1);
        assertThat(sender.sentCount(unknown)).isEqualTo(1);
    }

    @Test
    void cooldownThenSixthRequestInAnHourIsRejected() throws Exception {
        String email = unique("quota") + "@example.com";
        String ip = uniqueIp();

        requestCode(email, ip).andExpect(status().isAccepted());
        requestCode(email, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(lessThanOrEqualTo(30)));

        for (int i = 2; i <= 5; i++) {
            clock.advance(Duration.ofSeconds(31));
            requestCode(email, ip).andExpect(status().isAccepted());
        }

        clock.advance(Duration.ofSeconds(31));
        requestCode(email, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("Too many codes requested. Try again later."))
                .andExpect(jsonPath("$.retryAfterSeconds").value(greaterThan(30)));
        assertThat(sender.sentCount(email)).isEqualTo(5);
    }

    @Test
    void wrongCodeReportsAttemptsLeft() throws Exception {
        String email = unique("wrong") + "@example.com";
        String ip = uniqueIp();
        String challengeId = challengeIdFrom(requestCode(email, ip));
        String wrongCode = sender.lastCodeFor(email).equals("000000") ? "111111" : "000000";

        verify(challengeId, wrongCode, ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Wrong code, 4 attempts left"))
                .andExpect(jsonPath("$.attemptsLeft").value(4));

        verify(UUID.randomUUID().toString(), "123456", ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Code expired, request a new one"));
    }

    @Test
    void verifyIsLimitedToTenPerMinutePerIp() throws Exception {
        String ip = uniqueIp();
        for (int i = 0; i < 10; i++) {
            verify(UUID.randomUUID().toString(), "123456", ip).andExpect(status().isBadRequest());
        }
        verify(UUID.randomUUID().toString(), "123456", ip).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofSeconds(61));
        verify(UUID.randomUUID().toString(), "123456", ip).andExpect(status().isBadRequest());
    }

    @Test
    void bookingWorksWithTheOtpIssuedJwt() throws Exception {
        String token = loginWithCode(unique("booker") + "@example.com");
        List<TripSchedule> schedules = tripScheduleRepository
                .findByTravelDateAndRouteSourceIgnoreCaseAndRouteDestinationIgnoreCaseAndActiveTrue(
                        LocalDate.now().plusDays(1), "Patna", "Chapra");
        assertThat(schedules).isNotEmpty();
        Long scheduleId = schedules.get(0).getId();
        // Seeded trips have boarding/dropping points, so the booking must name one of each.
        JsonNode stops = objectMapper.readTree(mockMvc.perform(get("/api/schedules/{id}/stops", scheduleId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "tripScheduleId", scheduleId,
                                "seatNumber", 7,
                                "passengerName", "Asha Verma",
                                "passengerPhone", "9876543210",
                                "paymentMode", "PAY_ON_BOARD",
                                "boardingStopId", stops.get("boarding").get(0).get("id").asLong(),
                                "droppingStopId", stops.get("dropping").get(0).get("id").asLong()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seatNumber").value(7));

        mockMvc.perform(get("/api/my-bookings").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void profileUpdateRequiresLogin() throws Exception {
        mockMvc.perform(patch("/api/auth/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Nobody"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminPasswordLoginStillWorksAndAdminCannotUseCodes() throws Exception {
        String ip = uniqueIp();
        login("admin@narayantravels.in", "Admin123!", ip)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        String challengeId = challengeIdFrom(requestCode("admin@narayantravels.in", ip));
        String code = sender.lastCodeFor("admin@narayantravels.in");
        verify(challengeId, code, ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Admin accounts sign in on the admin console"));

        // Refusing the account must not roll back the spent code.
        verify(challengeId, code, ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Code expired, request a new one"));
    }

    @Test
    void disabledAccountIsRefusedAndTheCodeStaysSpent() throws Exception {
        String email = unique("disabled") + "@example.com";
        AppUser user = createAccount(email, "Secret123", UserRole.CUSTOMER, true);
        user.setActive(false);
        userRepository.save(user);

        String ip = uniqueIp();
        String challengeId = challengeIdFrom(requestCode(email, ip));
        String code = sender.lastCodeFor(email);
        verify(challengeId, code, ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("This account is disabled. Please contact support."));
        verify(challengeId, code, ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Code expired, request a new one"));
    }

    @Test
    void passwordLoginLocksAfterFiveAttemptsPerEmailAndIp() throws Exception {
        String email = unique("brute") + "@example.com";
        createAccount(email, "Secret123", UserRole.ADMIN, true);
        String attackerIp = uniqueIp();

        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password", attackerIp).andExpect(status().isUnauthorized());
        }
        login(email, "Secret123", attackerIp)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // The lock is per email+IP: the owner on another network is unaffected.
        login(email, "Secret123", uniqueIp()).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        login(email, "Secret123", attackerIp).andExpect(status().isOk());
    }

    @Test
    void parallelWrongPasswordsCannotSlipPastTheLockout() throws Exception {
        String email = unique("race") + "@example.com";
        createAccount(email, "Secret123", UserRole.ADMIN, true);
        String wrongPassword = "wrong-" + UUID.randomUUID();
        String ip = uniqueIp();
        int requests = 20;

        ExecutorService pool = Executors.newFixedThreadPool(requests);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return login(email, wrongPassword, ip).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(60, TimeUnit.SECONDS));
            }
            assertThat(passwordEncoder.checksOf(wrongPassword)).isLessThanOrEqualTo(5);
            assertThat(statuses).filteredOn(status -> status == 401).hasSize(5);
            assertThat(statuses).filteredOn(status -> status == 429).hasSize(requests - 5);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void smsChannelIsComingSoon() throws Exception {
        mockMvc.perform(post("/api/auth/otp/request")
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("channel", "SMS", "destination", "9876543210"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Mobile login is coming soon"));
    }

    @Test
    void configJsExposesLoginSettings() throws Exception {
        mockMvc.perform(get("/config.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("turnstileSiteKey: ''")))
                .andExpect(content().string(containsString("smsEnabled: false")));
    }

    /** An account as the old password sign-up (or the admin setup) would have left it. */
    private AppUser createAccount(String email, String password, UserRole role, boolean emailVerified) {
        AppUser user = new AppUser();
        user.setName("Ravi Kumar");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setActive(true);
        user.setEmailVerified(emailVerified);
        return userRepository.save(user);
    }

    private String loginWithCode(String email) throws Exception {
        String ip = uniqueIp();
        String challengeId = challengeIdFrom(requestCode(email, ip));
        return json(verify(challengeId, sender.lastCodeFor(email), ip)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private ResultActions requestCode(String email, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/otp/request")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("channel", "EMAIL", "destination", email))));
    }

    private ResultActions verify(String challengeId, String code, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/otp/verify")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("challengeId", challengeId, "code", code))));
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private String challengeIdFrom(ResultActions result) throws Exception {
        return json(result.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString())
                .get("challengeId").asText();
    }

    private JsonNode json(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Each test gets its own client IP so per-IP limits never leak between tests. */
    private static String uniqueIp() {
        int n = IP_COUNTER.incrementAndGet();
        return "10.77." + (n / 250) + "." + (1 + n % 250);
    }
}
