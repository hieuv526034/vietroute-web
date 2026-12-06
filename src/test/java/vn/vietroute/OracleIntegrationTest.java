package vn.vietroute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import vn.vietroute.auth.dto.UserDTO;
import vn.vietroute.auth.dto.request.UserRequest;
import vn.vietroute.auth.dto.search.FunctionSearch;
import vn.vietroute.auth.dto.search.RoleSearch;
import vn.vietroute.auth.dto.search.UserSearch;
import vn.vietroute.auth.entity.User;
import vn.vietroute.auth.repo.FunctionRepo;
import vn.vietroute.auth.repo.RoleRepo;
import vn.vietroute.auth.repo.UserRepo;
import vn.vietroute.auth.repo.UserRoleRepo;
import vn.vietroute.auth.security.UserPrincipal;
import vn.vietroute.auth.service.UserService;
import vn.vietroute.business.booking.constant.BookingPaymentKind;
import vn.vietroute.business.booking.constant.BookingStatus;
import vn.vietroute.business.booking.dto.request.BookingRequest;
import vn.vietroute.business.booking.dto.response.BookingResponse;
import vn.vietroute.business.booking.dto.search.BookingSearch;
import vn.vietroute.business.booking.dto.search.BookingTripSearch;
import vn.vietroute.business.booking.repo.BookingRepo;
import vn.vietroute.business.booking.service.BookingService;
import vn.vietroute.business.carrier.dto.search.CarrierSearch;
import vn.vietroute.business.carrier.dto.search.PublicCarrierSearch;
import vn.vietroute.business.carrier.repo.CarrierRepo;
import vn.vietroute.business.catalog.dto.request.CategoryRequest;
import vn.vietroute.business.catalog.dto.response.CategoryResponse;
import vn.vietroute.business.catalog.dto.search.CategorySearch;
import vn.vietroute.business.catalog.entity.Category;
import vn.vietroute.business.catalog.repo.CategoryRepo;
import vn.vietroute.business.catalog.service.CategoryService;
import vn.vietroute.business.report.dto.response.ReportSummaryResponse;
import vn.vietroute.business.report.dto.search.ReportCarrierSearch;
import vn.vietroute.business.report.dto.search.ReportSearch;
import vn.vietroute.business.report.repo.ReportRepo;
import vn.vietroute.business.trip.constant.TripChoiceKind;
import vn.vietroute.business.trip.dto.response.JourneyMatchResponse;
import vn.vietroute.business.trip.dto.response.JourneyResponse;
import vn.vietroute.business.trip.dto.response.RouteResponse;
import vn.vietroute.business.trip.dto.response.TripResponse;
import vn.vietroute.business.trip.dto.search.JourneySearch;
import vn.vietroute.business.trip.dto.search.TripChoiceSearch;
import vn.vietroute.business.trip.dto.search.TripSearch;
import vn.vietroute.business.trip.repo.JourneyRepo;
import vn.vietroute.business.trip.repo.RouteRepo;
import vn.vietroute.business.trip.repo.TripRepo;
import vn.vietroute.business.trip.repo.TripScheduleRepo;
import vn.vietroute.common.api_journal.dto.response.ApiJournalDetail;
import vn.vietroute.common.api_journal.dto.response.ApiJournalEntry;
import vn.vietroute.common.api_journal.dto.search.ApiJournalSearch;
import vn.vietroute.common.api_journal.repo.ApiJournalRepo;
import vn.vietroute.common.base.PageResponse;
import vn.vietroute.common.config.RootConfig;
import vn.vietroute.common.config.application.ConfigurationEnvironment;
import vn.vietroute.common.config.web.WebConfig;
import vn.vietroute.common.constant.ApplicationConstants.Business;
import vn.vietroute.common.constant.ApplicationConstants.Routes;
import vn.vietroute.common.jdbc.JdbcTransactions;

/** Kiểm thử tích hợp đầy đủ trên Oracle 26ai thật; tự bỏ qua khi không có VIETROUTE_TEST_ORACLE_URL. */
class OracleIntegrationTest {

    private static Map<String, String> testOverrides = Map.of();

    @Configuration
    static class OracleTestEnvConfig {

        @Bean
        @Primary
        ConfigurationEnvironment configurationEnvironment() {
            return new ConfigurationEnvironment(testOverrides::get, null);
        }
    }

    @Test
    void fullApplicationFlowWorksOnOracle26ai() throws Exception {
        String url = System.getenv("VIETROUTE_TEST_ORACLE_URL");
        String user = System.getenv("VIETROUTE_TEST_ORACLE_USER");
        String password = System.getenv("VIETROUTE_TEST_ORACLE_PASSWORD");
        String schema = System.getenv("VIETROUTE_TEST_ORACLE_SCHEMA");
        assumeTrue(url != null && !url.isBlank(), "Bỏ qua khi chưa cấu hình VIETROUTE_TEST_ORACLE_URL");
        Map<String, String> overrides = Map.ofEntries(
            Map.entry("VIETROUTE_DB_VENDOR", "oracle"),
            Map.entry("VIETROUTE_DB_URL", url),
            Map.entry("VIETROUTE_DB_USER", user),
            Map.entry("VIETROUTE_DB_PASSWORD", password),
            Map.entry("VIETROUTE_DB_SCHEMA", schema),
            Map.entry("VIETROUTE_DB_INIT_ENABLED", "true"),
            Map.entry("VIETROUTE_ACCESS_SYNC_ENABLED", "true"),
            Map.entry("VIETROUTE_DEFAULT_ACCOUNTS_ENABLED", "true"),
            Map.entry("VIETROUTE_BUSINESS_INIT_ENABLED", "true"),
            Map.entry("VIETROUTE_BOOTSTRAP_ADMIN_USERNAME", "admin"),
            Map.entry("VIETROUTE_BOOTSTRAP_ADMIN_EMAIL", "admin@vietroute.local"),
            Map.entry("VIETROUTE_BOOTSTRAP_ADMIN_PASSWORD", "AdminOracle#2026"),
            Map.entry("VIETROUTE_DEFAULT_CUSTOMER_EMAIL", "custom01@vietroute.local"),
            Map.entry("VIETROUTE_DEFAULT_CUSTOMER_PASSWORD", "custom1234"),
            Map.entry("VIETROUTE_DEFAULT_DRIVER_EMAIL", "driver01@vietroute.local"),
            Map.entry("VIETROUTE_DEFAULT_DRIVER_PASSWORD", "driver1234"),
            Map.entry("VIETROUTE_DEFAULT_OPERATOR_EMAIL", "operator01@vietroute.local"),
            Map.entry("VIETROUTE_DEFAULT_OPERATOR_PASSWORD", "operator1234"),
            Map.entry("VIETROUTE_JWT_SECRET", "oracle_test_secret_never_use_in_production_0123456789")
        );
        testOverrides = overrides;
        MockServletContext servletContext = new MockServletContext();
        AnnotationConfigWebApplicationContext root = new AnnotationConfigWebApplicationContext();
        AnnotationConfigWebApplicationContext web = new AnnotationConfigWebApplicationContext();
        try {
            root.setServletContext(servletContext);
            root.register(RootConfig.class, OracleTestEnvConfig.class);
            root.refresh();
            web.setServletContext(servletContext);
            web.setParent(root);
            web.register(WebConfig.class);
            web.refresh();

            UserRepo userRepo = root.getBean(UserRepo.class);
            RoleRepo roleRepo = root.getBean(RoleRepo.class);
            FunctionRepo functionRepo = root.getBean(FunctionRepo.class);
            UserRoleRepo userRoleRepo = root.getBean(UserRoleRepo.class);
            UserService userService = root.getBean(UserService.class);
            CategoryRepo categoryRepo = root.getBean(CategoryRepo.class);
            CarrierRepo carrierRepo = root.getBean(CarrierRepo.class);
            RouteRepo routeRepo = root.getBean(RouteRepo.class);
            TripRepo tripRepo = root.getBean(TripRepo.class);
            JourneyRepo journeyRepo = root.getBean(JourneyRepo.class);
            TripScheduleRepo scheduleRepo = root.getBean(TripScheduleRepo.class);
            BookingRepo bookingRepo = root.getBean(BookingRepo.class);
            ReportRepo reportRepo = root.getBean(ReportRepo.class);
            ApiJournalRepo journalRepo = root.getBean(ApiJournalRepo.class);
            JdbcTransactions tx = root.getBean(JdbcTransactions.class);

            // 1. Auth: đăng nhập admin, danh sách account, role, function, navigation, scope.
            UserRequest loginRequest = new UserRequest();
            loginRequest.setUsername("admin");
            loginRequest.setPassword("AdminOracle#2026");
            UserDTO login = userService.login(loginRequest);
            assertNotNull(login.getAccessToken());
            User admin = userRepo.load(login.getUser().getId());
            assertNotNull(admin);
            assertTrue(admin.getRoles().contains("ADMIN"));
            assertFalse(admin.getTargets().isEmpty());
            assertFalse(functionRepo.capabilities(admin.getId()).isEmpty());
            assertFalse(
                functionRepo.navigation(admin.getId(), Routes.DASHBOARD, Locale.forLanguageTag("vi")).isEmpty()
            );
            assertTrue(userRepo.search(new UserSearch()).getTotalElements() >= 46);
            assertTrue(roleRepo.all().size() >= 4);
            assertTrue(functionRepo.search(new FunctionSearch()).getTotalElements() >= 4);
            assertTrue(userRoleRepo.page(new RoleSearch()).getTotalElements() >= 7);

            // 2. Catalog: nhóm, cây 34 tỉnh, tìm kiếm tiếng Việt có dấu, kiểm tra propsValid.
            assertEquals(5, categoryRepo.allGroups().size());
            CategorySearch provinceTree = new CategorySearch();
            provinceTree.setRefType("PROVINCE");
            List<Category> provinces = categoryRepo.tree(provinceTree, false);
            assertEquals(34, provinces.size());
            CategorySearch wardSearch = new CategorySearch();
            wardSearch.setRefType("LOCATION");
            wardSearch.setQuery("Hoàn Kiếm");
            assertFalse(categoryRepo.tree(wardSearch, true).isEmpty());
            assertTrue(categoryRepo.propsValid("{\"nameEn\":\"Test\"}", "[]"));
            assertFalse(categoryRepo.propsValid("{\"unknown\":1}", "[]"));

            // 3. Carriers, Vehicles, Drivers, Routes, Trips, Bookings, Reports dưới quyền admin.
            authenticate(admin, "GET " + Routes.ADMIN_CARRIERS);
            assertEquals(7, carrierRepo.carriers(new CarrierSearch()).getTotalElements());
            assertEquals(7, carrierRepo.page(new PublicCarrierSearch()).getTotalElements());

            authenticate(admin, "GET " + Routes.ADMIN_VEHICLES);
            assertEquals(25, carrierRepo.vehicles(new CarrierSearch()).getTotalElements());

            authenticate(admin, "GET " + Routes.ADMIN_DRIVERS);
            assertEquals(25, carrierRepo.drivers(new CarrierSearch()).getTotalElements());

            authenticate(admin, "GET " + Routes.ADMIN_ROUTES);
            PageResponse<RouteResponse> routesPage = routeRepo.page(new CarrierSearch());
            assertEquals(28, routesPage.getTotalElements());
            long firstRouteId = routesPage.getContent().get(0).getId();
            tx.execute(conn -> {
                RouteResponse detail = routeRepo.find(firstRouteId, false, true);
                assertTrue(detail.getStops().size() >= 2);
                return null;
            });

            authenticate(admin, "GET " + Routes.ADMIN_TRIPS);
            PageResponse<TripResponse> tripsPage = tripRepo.page(new TripSearch());
            assertTrue(tripsPage.getTotalElements() >= 600);
            TripChoiceSearch choiceSearch = new TripChoiceSearch();
            choiceSearch.setKind(TripChoiceKind.CARRIER);
            authenticate(admin, "GET " + Routes.ADMIN_TRIPS + Routes.TRIP_CHOICES);
            assertEquals(7, tripRepo.choices(choiceSearch).getTotalElements());

            // 4. Journeys (public search + time filter + detail) & Daily schedule materialization.
            JourneySearch journeySearch = new JourneySearch();
            journeySearch.setFromTime(LocalTime.of(0, 0));
            journeySearch.setToTime(LocalTime.of(23, 59));
            PageResponse<JourneyMatchResponse> journeys = journeyRepo.search(journeySearch);
            assertTrue(journeys.getTotalElements() > 0);
            JourneyResponse journeyDetail = journeyRepo.find(journeys.getContent().get(0).getTripId());
            assertFalse(journeyDetail.getStops().isEmpty());
            assertFalse(journeyDetail.getSegments().isEmpty());

            ZoneId zone = ZoneId.of(Business.TIME_ZONE);
            Instant futureFrom = LocalDate.now(zone).plusDays(45).atStartOfDay(zone).toInstant();
            Instant futureTo = LocalDate.now(zone).plusDays(47).atStartOfDay(zone).toInstant();
            long materialized = tx.execute(conn -> {
                scheduleRepo.lockSchedule();
                scheduleRepo.lockVehicles();
                scheduleRepo.lockDrivers();
                return scheduleRepo.materialize(futureFrom, futureTo);
            });
            assertTrue(materialized > 0);
            long materializedAgain = tx.execute(conn -> {
                scheduleRepo.lockSchedule();
                return scheduleRepo.materialize(futureFrom, futureTo);
            });
            assertEquals(0, materializedAgain);

            // 5. Bookings & Reports.
            authenticate(admin, "GET " + Routes.ADMIN_BOOKINGS);
            PageResponse<BookingResponse> bookingsPage = bookingRepo.page(new BookingSearch(), null);
            assertTrue(bookingsPage.getTotalElements() >= 3000);
            authenticate(admin, "GET " + Routes.ADMIN_BOOKINGS + Routes.BOOKING_TRIPS);
            assertTrue(bookingRepo.choices(new BookingTripSearch()).getTotalElements() > 0);

            authenticate(admin, "GET " + Routes.ADMIN_REPORT_CARRIERS);
            assertEquals(7, reportRepo.carriers(new ReportCarrierSearch()).getTotalElements());
            authenticate(admin, "GET " + Routes.ADMIN_REPORTS);
            ReportSearch reportSearch = new ReportSearch();
            reportSearch.setFromDate(LocalDate.now(zone).minusDays(30));
            reportSearch.setToDate(LocalDate.now(zone).plusDays(60));
            ReportSummaryResponse summary = reportRepo.summary(reportSearch);
            assertTrue(summary.getTripCount() >= 600);
            assertTrue(summary.getBookingCount() >= 3000);
            assertTrue(summary.getConfirmedValue().compareTo(BigDecimal.ZERO) > 0);

            // 6. API Journal append, page, find, cleanup.
            UUID journalId = UUID.randomUUID();
            ApiJournalEntry entry = new ApiJournalEntry(
                journalId,
                Instant.now(),
                "oracle-trace-001",
                "GET",
                "/api/v1/trips",
                "JourneyAPI.search",
                200,
                12L,
                "S000",
                "success.ok",
                "",
                "",
                admin.getId(),
                admin.getUsername()
            );
            journalRepo.append(
                new ApiJournalDetail(entry, "oracle-test-node", "/api/v1/trips", Map.of("lang", "vi"), "", "", "NONE")
            );
            ApiJournalSearch jSearch = new ApiJournalSearch();
            jSearch.setTraceId("oracle-trace-001");
            assertEquals(1, journalRepo.page(jSearch, 60).getTotalElements());
            assertNotNull(journalRepo.find(journalId, 60));
            journalRepo.cleanup(60, 10000);

            // 7. Write/CRUD/Transaction/Trigger: Category create/update & Booking full lifecycle (reserve/release).
            CategoryService categoryService = root.getBean(CategoryService.class);
            CategoryRequest newVehicleType = new CategoryRequest();
            newVehicleType.setRefType("VEHICLE_TYPE");
            newVehicleType.setCode("ORACLETESTVT");
            newVehicleType.setName("Xe thử nghiệm Oracle");
            newVehicleType.setDescription("Kiểm tra trigger category_guard và JSON props");
            newVehicleType.setActive(true);
            newVehicleType.setSortOrder(99);
            newVehicleType.setProps(Map.of("nameEn", "Oracle Test Bus", "seatCount", 24));
            authenticate(admin, "POST " + Routes.ADMIN_CATEGORIES);
            CategoryResponse createdCat = categoryService.createCategory(
                newVehicleType,
                UserPrincipal.current(),
                Locale.forLanguageTag("vi")
            );
            assertEquals("ORACLETESTVT", createdCat.getCode());
            newVehicleType.setName("Xe thử nghiệm Oracle cập nhật");
            newVehicleType.setVersion(createdCat.getVersion());
            authenticate(admin, "PUT " + Routes.ADMIN_CATEGORIES + "/{id}");
            CategoryResponse updatedCat = categoryService.updateCategory(
                createdCat.getId(),
                newVehicleType,
                UserPrincipal.current(),
                Locale.forLanguageTag("vi")
            );
            assertEquals("Xe thử nghiệm Oracle cập nhật", updatedCat.getName());

            BookingService bookingService = root.getBean(BookingService.class);
            JourneyMatchResponse openJourney = journeys.getContent().get(0);
            UUID bookingKey = UUID.randomUUID();
            BookingRequest createReq = new BookingRequest();
            createReq.setTripId(openJourney.getTripId());
            createReq.setPickupStopId(openJourney.getPickupStopId());
            createReq.setDropoffStopId(openJourney.getDropoffStopId());
            createReq.setSeats(2);
            createReq.setContactName("Khách kiểm thử Oracle");
            createReq.setContactPhone("0912345678");
            createReq.setNote("Đơn kiểm thử giao dịch Oracle 26ai");
            createReq.setRequestKey(bookingKey);
            authenticate(admin, "POST " + Routes.ADMIN_BOOKINGS);
            BookingResponse createdBooking = bookingService.create(createReq, UserPrincipal.current());
            assertEquals(BookingStatus.PENDING, createdBooking.getStatus());
            // Idempotent replay with same requestKey returns existing booking without duplicate insert.
            BookingResponse replayedBooking = bookingService.create(createReq, UserPrincipal.current());
            assertEquals(createdBooking.getId(), replayedBooking.getId());

            BookingRequest confirmReq = new BookingRequest();
            confirmReq.setStatus(BookingStatus.CONFIRMED);
            confirmReq.setNote("Xác nhận giữ chỗ");
            confirmReq.setVersion(createdBooking.getVersion());
            authenticate(admin, "PUT " + Routes.ADMIN_BOOKINGS + Routes.BOOKING_STATE);
            BookingResponse confirmedBooking = bookingService.state(
                createdBooking.getId(),
                confirmReq,
                UserPrincipal.current()
            );
            assertEquals(BookingStatus.CONFIRMED, confirmedBooking.getStatus());

            BookingRequest payReq = new BookingRequest();
            payReq.setKind(BookingPaymentKind.PAYMENT);
            payReq.setAmount(confirmedBooking.getTotalPrice());
            payReq.setNote("Thu đủ tiền vé");
            payReq.setRequestKey(UUID.randomUUID());
            payReq.setVersion(confirmedBooking.getVersion());
            authenticate(admin, "PUT " + Routes.ADMIN_BOOKINGS + Routes.BOOKING_PAYMENT);
            BookingResponse paidBooking = bookingService.payment(
                createdBooking.getId(),
                payReq,
                UserPrincipal.current()
            );
            assertEquals(0, paidBooking.getTotalPrice().compareTo(paidBooking.getPaidAmount()));

            BookingRequest cancelReq = new BookingRequest();
            cancelReq.setStatus(BookingStatus.CANCELLED);
            cancelReq.setNote("Hủy đơn kiểm thử để trả chỗ");
            cancelReq.setVersion(paidBooking.getVersion());
            authenticate(admin, "PUT " + Routes.ADMIN_BOOKINGS + Routes.BOOKING_STATE);
            BookingResponse cancelledBooking = bookingService.state(
                createdBooking.getId(),
                cancelReq,
                UserPrincipal.current()
            );
            assertEquals(BookingStatus.CANCELLED, cancelledBooking.getStatus());

            BookingRequest refundReq = new BookingRequest();
            refundReq.setKind(BookingPaymentKind.REFUND);
            refundReq.setAmount(paidBooking.getPaidAmount());
            refundReq.setNote("Hoàn đủ tiền vé");
            refundReq.setRequestKey(UUID.randomUUID());
            refundReq.setVersion(cancelledBooking.getVersion());
            authenticate(admin, "PUT " + Routes.ADMIN_BOOKINGS + Routes.BOOKING_PAYMENT);
            BookingResponse refundedBooking = bookingService.payment(
                createdBooking.getId(),
                refundReq,
                UserPrincipal.current()
            );
            assertEquals(0, paidBooking.getPaidAmount().compareTo(refundedBooking.getRefundedAmount()));
            assertTrue(refundedBooking.getEvents().size() >= 5);
        } finally {
            SecurityContextHolder.clearContext();
            web.close();
            root.close();
        }
    }

    private static void authenticate(User user, String target) {
        UserPrincipal principal = new UserPrincipal(user, target);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, List.of())
        );
    }
}
