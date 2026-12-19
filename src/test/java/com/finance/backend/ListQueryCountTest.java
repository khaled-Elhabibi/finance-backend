package com.finance.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManagerFactory;
import com.finance.backend.auth.SignedIn;

/**
 * No N+1: each list costs a fixed number of SQL statements per page, however many rows, links, items and categories
 * the page holds. Counted with Hibernate statistics around the real endpoints.
 */
@SignedIn
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test",
        "spring.jpa.properties.hibernate.generate_statistics=true"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ListQueryCountTest {

    private static final int ROWS = 6;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EntityManagerFactory emf;

    Statistics stats;

    @BeforeEach
    void seed() throws Exception {
        jdbc.sql("truncate transactions, receipts cascade").update();
        stats = emf.unwrap(SessionFactory.class).getStatistics();
        List<String> categories = jdbc.sql("select id from categories order by position").query(String.class).list();

        // Every receipt logged, except one; every transaction with two items, a receipt and its own category.
        receipt(Instant.parse("2026-12-01T08:00:00Z"));
        for (int i = 0; i < ROWS; i++) {
            UUID receipt = receipt(Instant.parse("2026-12-02T08:00:00Z").plusSeconds(i));
            mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content("""
                    {"occurredOn":"2026-12-%02d","merchant":"Shop %d","totalAmount":"4.50","currency":"EGP",
                     "categoryId":"%s","receiptId":"%s",
                     "items":[{"name":"A","quantity":"1","unitPrice":"3"},{"name":"B","quantity":"0.5","unitPrice":"3"}]}"""
                    .formatted(i + 1, i, categories.get(i % categories.size()), receipt)))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    void receiptsListIsOneStatementPerPage() throws Exception {
        String first = counting(1, () -> mvc.perform(get("/api/receipts").param("pageSize", "4"))
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[0].transaction.totalAmount").value("4.50"))
                .andReturn().getResponse().getContentAsString());

        counting(1, () -> mvc.perform(get("/api/receipts").param("pageSize", "4")
                        .param("pageToken", (String) JsonPath.read(first, "$.nextPageToken")))
                .andExpect(jsonPath("$.items", hasSize(ROWS + 1 - 4)))
                .andExpect(jsonPath("$.items[2].transaction").doesNotExist())
                .andReturn().getResponse().getContentAsString());
    }

    @Test
    void transactionsListIsTwoStatementsPerPage() throws Exception {
        String first = counting(2, () -> mvc.perform(get("/api/transactions").param("pageSize", "4"))
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[0].category.slug").exists())
                .andExpect(jsonPath("$.items[0].receiptId").exists())
                .andExpect(jsonPath("$.items[0].items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].items[1].quantity").value("0.5"))
                .andReturn().getResponse().getContentAsString());

        counting(2, () -> mvc.perform(get("/api/transactions").param("pageSize", "4")
                        .param("pageToken", (String) JsonPath.read(first, "$.nextPageToken")))
                .andExpect(jsonPath("$.items", hasSize(ROWS - 4)))
                .andExpect(jsonPath("$.items[1].items", hasSize(2)))
                .andReturn().getResponse().getContentAsString());
    }

    private String counting(long expected, Request request) throws Exception {
        stats.clear();
        String body = request.run();
        assertThat(stats.getPrepareStatementCount()).as("SQL statements").isEqualTo(expected);
        return body;
    }

    private UUID receipt(Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into receipts (id, object_key, file_name, content_type, size_bytes, uploaded_at)"
                        + " values (:id, :key, 'r.jpg', 'image/jpeg', 10, :at)")
                .param("id", id)
                .param("key", "receipts/2026/12/" + id + ".jpg")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        return id;
    }

    @FunctionalInterface
    interface Request {
        String run() throws Exception;
    }
}
