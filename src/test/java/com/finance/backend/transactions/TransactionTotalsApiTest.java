package com.finance.backend.transactions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.finance.backend.TestcontainersConfiguration;
import com.finance.backend.auth.SignedIn;

/** FIN-30: totals per week (Saturday to Friday) and per day, against a real Postgres. */
@SignedIn
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test", "app.transactions.default-currency=EGP"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionTotalsApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    String foodDrink;

    @BeforeEach
    void clean() {
        jdbc.sql("truncate transactions, receipts cascade").update();
        foodDrink = jdbc.sql("select id from categories where slug = 'food_drink'").query(String.class).single();
    }

    private void add(String date, String total, String currency) throws Exception {
        String json = """
                {"occurredOn":"%s","merchant":"Shop","totalAmount":"%s","currency":"%s","categoryId":"%s"}"""
                .formatted(date, total, currency, foodDrink);
        mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
    }

    @Test
    void groupsDaysIntoSaturdayToFridayWeeks() throws Exception {
        // Saturday 2026-12-05 to Friday 2026-12-11, then Saturday 2026-12-12 onwards.
        add("2026-12-12", "8.00", "EGP");
        add("2026-12-12", "2.00", "EGP");
        add("2026-12-11", "3.50", "EGP");
        add("2026-12-05", "1.25", "EGP");

        mvc.perform(get("/api/transactions/totals?from=2026-12-01&to=2026-12-14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EGP"))
                .andExpect(jsonPath("$.weeks", hasSize(2)))
                .andExpect(jsonPath("$.weeks[0].start").value("2026-12-12"))
                .andExpect(jsonPath("$.weeks[0].end").value("2026-12-14"))
                .andExpect(jsonPath("$.weeks[0].amount").value("10.00"))
                .andExpect(jsonPath("$.weeks[0].count").value(2))
                .andExpect(jsonPath("$.weeks[0].days", hasSize(1)))
                .andExpect(jsonPath("$.weeks[0].days[0].date").value("2026-12-12"))
                .andExpect(jsonPath("$.weeks[0].days[0].amount").value("10.00"))
                .andExpect(jsonPath("$.weeks[1].start").value("2026-12-05"))
                .andExpect(jsonPath("$.weeks[1].end").value("2026-12-11"))
                .andExpect(jsonPath("$.weeks[1].amount").value("4.75"))
                .andExpect(jsonPath("$.weeks[1].count").value(2))
                .andExpect(jsonPath("$.weeks[1].days[0].date").value("2026-12-11"))
                .andExpect(jsonPath("$.weeks[1].days[1].date").value("2026-12-05"));
    }

    @Test
    void weekCutByTheRangeIsClippedAndOnlyCountsInside() throws Exception {
        add("2026-12-06", "100.00", "EGP");
        add("2026-12-09", "5.00", "EGP");

        mvc.perform(get("/api/transactions/totals?from=2026-12-08&to=2026-12-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks", hasSize(1)))
                .andExpect(jsonPath("$.weeks[0].start").value("2026-12-08"))
                .andExpect(jsonPath("$.weeks[0].end").value("2026-12-10"))
                .andExpect(jsonPath("$.weeks[0].amount").value("5.00"));
    }

    @Test
    void otherCurrenciesCountedNotAdded() throws Exception {
        add("2026-12-14", "10.00", "EGP");
        add("2026-12-14", "30.00", "USD");

        mvc.perform(get("/api/transactions/totals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks[0].amount").value("10.00"))
                .andExpect(jsonPath("$.weeks[0].count").value(1))
                .andExpect(jsonPath("$.weeks[0].otherCount").value(1))
                .andExpect(jsonPath("$.weeks[0].days[0].otherCount").value(1));
    }

    @Test
    void emptyRangeHasNoWeeks() throws Exception {
        mvc.perform(get("/api/transactions/totals?from=2026-12-01&to=2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks", hasSize(0)));
    }

    @Test
    void reversedRangeIs400() throws Exception {
        mvc.perform(get("/api/transactions/totals?from=2026-12-10&to=2026-12-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void badDateIs400() throws Exception {
        mvc.perform(get("/api/transactions/totals?from=yesterday")).andExpect(status().isBadRequest());
    }
}
