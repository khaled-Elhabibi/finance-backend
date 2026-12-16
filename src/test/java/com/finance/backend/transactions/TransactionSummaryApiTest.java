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
import com.jayway.jsonpath.JsonPath;
import com.finance.backend.auth.SignedIn;

/**
 * FIN-24 / FIN-27: the total for a date range, and the list filtered to the same range, against a real Postgres.
 */
@SignedIn
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test", "app.transactions.default-currency=EGP"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionSummaryApiTest {

    private static final String DECEMBER = "from=2026-12-01&to=2026-12-31";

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
    void sumsDefaultCurrencyInRangeInclusive() throws Exception {
        // Future dates can't be saved, so this checks both edges on November.
        add("2026-10-31", "10.00", "EGP");
        add("2026-11-01", "20.50", "EGP");
        add("2026-11-30", "5.25", "EGP");
        add("2026-12-01", "7.00", "EGP");

        mvc.perform(get("/api/transactions/summary?from=2026-11-01&to=2026-11-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-11-01"))
                .andExpect(jsonPath("$.to").value("2026-11-30"))
                .andExpect(jsonPath("$.currency").value("EGP"))
                .andExpect(jsonPath("$.amount").value("25.75"))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.otherCurrencies", hasSize(0)));
    }

    @Test
    void countsOtherCurrenciesWithoutSumming() throws Exception {
        add("2026-12-05", "10.00", "EGP");
        add("2026-12-06", "30.00", "USD");
        add("2026-12-07", "5.00", "USD");
        add("2026-12-08", "1.00", "EUR");

        mvc.perform(get("/api/transactions/summary?" + DECEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("10.00"))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.otherCurrencies", hasSize(2)))
                .andExpect(jsonPath("$.otherCurrencies[0].currency").value("EUR"))
                .andExpect(jsonPath("$.otherCurrencies[0].count").value(1))
                .andExpect(jsonPath("$.otherCurrencies[1].currency").value("USD"))
                .andExpect(jsonPath("$.otherCurrencies[1].count").value(2));
    }

    @Test
    void onlyOtherCurrencyGivesZero() throws Exception {
        add("2026-12-06", "30.00", "USD");

        mvc.perform(get("/api/transactions/summary?" + DECEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("0.00"))
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.otherCurrencies[0].currency").value("USD"));
    }

    @Test
    void emptyPeriodGivesZero() throws Exception {
        mvc.perform(get("/api/transactions/summary?" + DECEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EGP"))
                .andExpect(jsonPath("$.amount").value("0.00"))
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void noRangeMeansAllTime() throws Exception {
        add("2025-03-10", "100.00", "EGP");
        add("2026-12-10", "1150.50", "EGP");

        mvc.perform(get("/api/transactions/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("1250.50"))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").doesNotExist());
    }

    @Test
    void listFiltersByRange() throws Exception {
        add("2026-10-31", "1.00", "EGP");
        add("2026-11-01", "2.00", "EGP");
        add("2026-11-30", "3.00", "EGP");
        add("2026-12-01", "4.00", "EGP");

        mvc.perform(get("/api/transactions?from=2026-11-01&to=2026-11-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].occurredOn").value("2026-11-30"))
                .andExpect(jsonPath("$.items[1].occurredOn").value("2026-11-01"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void filteredListPagesWithinRange() throws Exception {
        add("2026-12-03", "1.00", "EGP");
        add("2026-12-02", "2.00", "EGP");
        add("2026-12-01", "3.00", "EGP");
        add("2026-11-30", "4.00", "EGP");

        String first = mvc.perform(get("/api/transactions?pageSize=2&" + DECEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(first, "$.nextPageToken");

        mvc.perform(get("/api/transactions").param("pageSize", "2").param("pageToken", token)
                        .param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].occurredOn").value("2026-12-01"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void onlyStartDateKeepsThatDayOnwards() throws Exception {
        add("2026-11-30", "1.00", "EGP");
        add("2026-12-01", "2.00", "EGP");
        add("2026-12-05", "3.00", "EGP");

        mvc.perform(get("/api/transactions?from=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].occurredOn").value("2026-12-05"))
                .andExpect(jsonPath("$.items[1].occurredOn").value("2026-12-01"));
        mvc.perform(get("/api/transactions/summary?from=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-01"))
                .andExpect(jsonPath("$.to").doesNotExist())
                .andExpect(jsonPath("$.amount").value("5.00"))
                .andExpect(jsonPath("$.count").value(2));
    }

    @Test
    void onlyEndDateKeepsUpToThatDay() throws Exception {
        add("2026-11-30", "1.00", "EGP");
        add("2026-12-01", "2.00", "EGP");
        add("2026-12-05", "3.00", "EGP");

        mvc.perform(get("/api/transactions?to=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].occurredOn").value("2026-12-01"))
                .andExpect(jsonPath("$.items[1].occurredOn").value("2026-11-30"));
        mvc.perform(get("/api/transactions/summary?to=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").value("2026-12-01"))
                .andExpect(jsonPath("$.amount").value("3.00"))
                .andExpect(jsonPath("$.count").value(2));
    }

    @Test
    void sameStartAndEndDateIsOneDay() throws Exception {
        add("2026-11-30", "1.00", "EGP");
        add("2026-12-01", "2.00", "EGP");

        mvc.perform(get("/api/transactions?from=2026-12-01&to=2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].occurredOn").value("2026-12-01"));
    }

    @Test
    void listRejectsReversedRange() throws Exception {
        mvc.perform(get("/api/transactions?from=2026-12-31&to=2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The start date must be on or before the end date."));
    }

    @Test
    void rejectsBadDate() throws Exception {
        mvc.perform(get("/api/transactions/summary?from=2026-13-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Dates must look like 2026-12-31."));
    }

    @Test
    void rejectsReversedRange() throws Exception {
        mvc.perform(get("/api/transactions/summary?from=2026-12-31&to=2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The start date must be on or before the end date."));
    }
}
