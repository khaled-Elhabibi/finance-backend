package com.finance.backend.transactions;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.finance.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

/** The category filter, shared by the list, the summary and the weekly totals, against a real Postgres. */
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test", "app.transactions.default-currency=EGP"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionFilterApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    String foodDrink;
    String groceries;
    String transport;

    @BeforeEach
    void seed() throws Exception {
        jdbc.sql("truncate transactions, receipts cascade").update();
        foodDrink = category("food_drink");
        groceries = category("groceries");
        transport = category("transport");

        add("2026-12-04", "Cafe", "10.00", foodDrink);
        add("2026-12-03", "Market", "20.00", groceries);
        add("2026-12-02", "Taxi", "40.00", transport);
        add("2026-11-30", "Old cafe", "80.00", foodDrink);
    }

    /** The categories are shared with the other tests on this database. */
    @AfterEach
    void unarchive() {
        jdbc.sql("update categories set archived_at = null").update();
    }

    private String category(String slug) {
        return jdbc.sql("select id from categories where slug = :slug").param("slug", slug).query(String.class).single();
    }

    private void add(String date, String merchant, String total, String categoryId) throws Exception {
        String json = """
                {"occurredOn":"%s","merchant":"%s","totalAmount":"%s","currency":"EGP","categoryId":"%s"}"""
                .formatted(date, merchant, total, categoryId);
        mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
    }

    @Test
    void listKeepsOnlyTheCategory() throws Exception {
        mvc.perform(get("/api/transactions").param("categoryId", foodDrink))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Cafe", "Old cafe")));
    }

    @Test
    void severalCategoriesMatchAnyOfThem() throws Exception {
        mvc.perform(get("/api/transactions").param("categoryId", groceries, transport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Market", "Taxi")));
    }

    @Test
    void categoryAndDatesMustBothMatch() throws Exception {
        mvc.perform(get("/api/transactions").param("categoryId", foodDrink).param("from", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Cafe")));
    }

    @Test
    void filteredListPagesWithinTheCategory() throws Exception {
        String first = mvc.perform(get("/api/transactions").param("pageSize", "1").param("categoryId", foodDrink))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Cafe")))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(first, "$.nextPageToken");

        mvc.perform(get("/api/transactions").param("pageSize", "1").param("categoryId", foodDrink)
                        .param("pageToken", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Old cafe")))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void summaryAddsUpOnlyTheCategory() throws Exception {
        mvc.perform(get("/api/transactions/summary").param("categoryId", foodDrink))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("90.00"))
                .andExpect(jsonPath("$.count").value(2));
    }

    @Test
    void weeklyTotalsAddUpOnlyTheCategory() throws Exception {
        // 2026-12-02 to 2026-12-04 and 2026-11-30 are all in the week from Saturday 2026-11-28.
        mvc.perform(get("/api/transactions/totals").param("categoryId", foodDrink))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks", hasSize(1)))
                .andExpect(jsonPath("$.weeks[0].amount").value("90.00"))
                .andExpect(jsonPath("$.weeks[0].days[*].date", contains("2026-12-04", "2026-11-30")));
    }

    @Test
    void archivedCategoryStillFilters() throws Exception {
        jdbc.sql("update categories set archived_at = now() where slug = 'transport'").update();

        mvc.perform(get("/api/transactions").param("categoryId", transport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].merchant", contains("Taxi")));
    }

    @Test
    void unknownCategoryMatchesNothing() throws Exception {
        mvc.perform(get("/api/transactions").param("categoryId", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void blankCategoryIsNoRestriction() throws Exception {
        mvc.perform(get("/api/transactions").param("categoryId", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(4)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/summary", "/totals"})
    void malformedCategoryIs400(String path) throws Exception {
        mvc.perform(get("/api/transactions" + path).param("categoryId", "food"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unknown category."));
    }
}
