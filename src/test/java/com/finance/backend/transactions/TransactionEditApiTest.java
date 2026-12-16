package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.finance.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import com.finance.backend.auth.SignedIn;

/** FIN-25: view, edit and delete a transaction, against a real Postgres. */
@SignedIn
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test", "app.transactions.default-currency=EGP"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionEditApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    String foodDrink;
    String groceries;

    @BeforeEach
    void clean() {
        jdbc.sql("truncate transactions, receipts cascade").update();
        jdbc.sql("update categories set archived_at = null").update();
        foodDrink = categoryId("food_drink");
        groceries = categoryId("groceries");
    }

    private String categoryId(String slug) {
        return jdbc.sql("select id from categories where slug = :slug").param("slug", slug).query(String.class)
                .single();
    }

    private UUID receipt() {
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into receipts (id, object_key, file_name, content_type, size_bytes, uploaded_at)"
                        + " values (:id, :key, 'coffee.jpg', 'image/jpeg', 10, :at)")
                .param("id", id)
                .param("key", "receipts/2026/12/" + id + ".jpg")
                .param("at", Instant.parse("2026-12-11T09:00:00Z").atOffset(ZoneOffset.UTC))
                .update();
        return id;
    }

    private static final String COFFEE = """
            {"occurredOn":"2026-12-11","occurredTime":"08:45","merchant":"Bean There","totalAmount":"5.00","currency":"EGP",
             "categoryId":"%s","note":"Morning coffee"%s,
             "items":[{"name":"Flat white","quantity":"1","unitPrice":"3.00"},
                      {"name":"Croissant","quantity":"1","unitPrice":"1.50"}]}""";

    /** Creates the coffee transaction; returns {id, etag}. */
    private String[] createCoffee(UUID receipt) throws Exception {
        MvcResult result = mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON)
                        .content(COFFEE.formatted(foodDrink,
                                receipt == null ? "" : ",\"receiptId\":\"" + receipt + "\"")))
                .andExpect(status().isCreated())
                .andExpect(header().exists("ETag"))
                .andReturn();
        return new String[] {JsonPath.read(result.getResponse().getContentAsString(), "$.id"),
                result.getResponse().getHeader("ETag")};
    }

    private ResultActions update(String id, String ifMatch, String json) throws Exception {
        var request = put("/api/transactions/" + id).contentType(MediaType.APPLICATION_JSON).content(json);
        if (ifMatch != null) {
            request.header("If-Match", ifMatch);
        }
        return mvc.perform(request);
    }

    private String edited(String categoryId, String receiptJson, String items) {
        return """
                {"occurredOn":"2026-12-09","merchant":"Bean There Cafe","totalAmount":"7.25","currency":"usd",
                 "categoryId":"%s"%s,"items":%s}""".formatted(categoryId, receiptJson, items);
    }

    // --- Read ---

    @Test
    void getsOneTransactionWithItemsAndAnETag() throws Exception {
        UUID receipt = receipt();
        String[] created = createCoffee(receipt);

        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", created[1]))
                .andExpect(jsonPath("$.id").value(created[0]))
                .andExpect(jsonPath("$.occurredTime").value("08:45"))
                .andExpect(jsonPath("$.merchant").value("Bean There"))
                .andExpect(jsonPath("$.totalAmount").value("5.00"))
                .andExpect(jsonPath("$.category.slug").value("food_drink"))
                .andExpect(jsonPath("$.note").value("Morning coffee"))
                .andExpect(jsonPath("$.receiptId").value(receipt.toString()))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].name").value("Flat white"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists());
    }

    @Test
    void getShowsAnArchivedCategory() throws Exception {
        String[] created = createCoffee(null);
        jdbc.sql("update categories set archived_at = now() where slug = 'food_drink'").update();

        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category.name").value("Food & drink"))
                .andExpect(jsonPath("$.category.color").value("#F97316"));
    }

    @Test
    void unknownOrMalformedIdGives404() throws Exception {
        mvc.perform(get("/api/transactions/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Transaction not found."));
        mvc.perform(get("/api/transactions/not-a-uuid")).andExpect(status().isNotFound());
        update(UUID.randomUUID().toString(), "\"x\"", edited(foodDrink, "", "[]")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/transactions/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    // --- Update ---

    @Test
    void updateReplacesFieldsAndItemsAndGivesANewETag() throws Exception {
        String[] created = createCoffee(null);
        String createdAt = JsonPath.read(mvc.perform(get("/api/transactions/" + created[0]))
                .andReturn().getResponse().getContentAsString(), "$.createdAt");

        // Items: the first changed, the second removed, two new ones added.
        String items = """
                [{"name":"Large flat white","quantity":"2","unitPrice":"3.25"},
                 {"name":"Water","quantity":"1","unitPrice":"0.50"},
                 {"name":"Tip","unitPrice":"0.25"}]""";
        MvcResult result = update(created[0], created[1], edited(groceries, "", items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(created[0]))
                .andExpect(jsonPath("$.occurredOn").value("2026-12-09"))
                .andExpect(jsonPath("$.occurredTime").doesNotExist()) // sent without a time: cleared
                .andExpect(jsonPath("$.merchant").value("Bean There Cafe"))
                .andExpect(jsonPath("$.totalAmount").value("7.25"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.category.slug").value("groceries"))
                .andExpect(jsonPath("$.note").doesNotExist())
                .andExpect(jsonPath("$.source").value("manual"))
                .andExpect(jsonPath("$.createdAt").value(createdAt))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].name").value("Large flat white"))
                .andExpect(jsonPath("$.items[0].quantity").value("2"))
                .andExpect(jsonPath("$.items[2].name").value("Tip"))
                .andExpect(jsonPath("$.items[2].quantity").value("1"))
                .andReturn();
        String newEtag = result.getResponse().getHeader("ETag");
        assertThat(newEtag).isNotNull().isNotEqualTo(created[1]);

        // Stored as sent, in order.
        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(header().string("ETag", newEtag))
                .andExpect(jsonPath("$.items[*].name").value(
                        org.hamcrest.Matchers.contains("Large flat white", "Water", "Tip")));
        assertThat(jdbc.sql("select count(*) from transaction_items").query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void updateCanRemoveEveryItem() throws Exception {
        String[] created = createCoffee(null);

        update(created[0], created[1], edited(foodDrink, "", "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
        assertThat(jdbc.sql("select count(*) from transaction_items").query(Long.class).single()).isZero();
    }

    @Test
    void updateValidatesLikeCreateAndChangesNothing() throws Exception {
        String[] created = createCoffee(null);

        update(created[0], created[1], """
                {"occurredOn":"2999-01-01","merchant":"","totalAmount":"0","currency":"EGP","categoryId":"%s",
                 "items":[{"name":"","unitPrice":"1.001"}]}""".formatted(foodDrink))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.occurredOn").value("Date can't be in the future."))
                .andExpect(jsonPath("$.fieldErrors.merchant").exists())
                .andExpect(jsonPath("$.fieldErrors.totalAmount").exists())
                .andExpect(jsonPath("$.fieldErrors['items[0].name']").exists())
                .andExpect(jsonPath("$.fieldErrors['items[0].unitPrice']").exists());

        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(header().string("ETag", created[1]))
                .andExpect(jsonPath("$.merchant").value("Bean There"))
                .andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    void archivedCategoryCanBeKeptButNotChosen() throws Exception {
        String[] created = createCoffee(null);
        jdbc.sql("update categories set archived_at = now() where slug in ('food_drink', 'groceries')").update();

        update(created[0], created[1], edited(groceries, "", "[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.categoryId").value("Choose a category."));

        update(created[0], created[1], edited(foodDrink, "", "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category.slug").value("food_drink"));
    }

    private static String receiptJson(UUID receipt) {
        return ",\"receiptId\":\"" + receipt + "\"";
    }

    @Test
    void receiptCanBeAttachedLater() throws Exception {
        UUID receipt = receipt();
        String[] created = createCoffee(null);

        update(created[0], created[1], edited(foodDrink, receiptJson(receipt), "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").value(receipt.toString()));

        mvc.perform(get("/api/receipts/" + receipt))
                .andExpect(jsonPath("$.transaction.id").value(created[0]));
    }

    @Test
    void receiptCanBeSwappedAndTheOldOneIsUnlogged() throws Exception {
        UUID a = receipt();
        UUID b = receipt();
        String[] created = createCoffee(a);

        update(created[0], created[1], edited(foodDrink, receiptJson(b), "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").value(b.toString()));

        mvc.perform(get("/api/receipts/" + a)).andExpect(jsonPath("$.transaction").doesNotExist());
        mvc.perform(get("/api/receipts/" + b)).andExpect(jsonPath("$.transaction.id").value(created[0]));
    }

    @Test
    void receiptCanStayOrBeUnlinked() throws Exception {
        UUID receipt = receipt();
        String[] created = createCoffee(receipt);

        String etag = update(created[0], created[1], edited(foodDrink, receiptJson(receipt), "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").value(receipt.toString()))
                .andReturn().getResponse().getHeader("ETag");

        update(created[0], etag, edited(foodDrink, "", "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").doesNotExist());

        // The receipt stays, and is no longer logged.
        mvc.perform(get("/api/receipts/" + receipt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction").doesNotExist());
    }

    @Test
    void linkingAnUnknownReceiptGives400() throws Exception {
        String[] created = createCoffee(null);

        update(created[0], created[1], edited(foodDrink, receiptJson(UUID.randomUUID()), "[]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.receiptId").value("This receipt no longer exists."));
    }

    @Test
    void linkingAReceiptLoggedElsewhereGives409AndChangesNothing() throws Exception {
        UUID a = receipt();
        String[] t1 = createCoffee(a);
        String[] t2 = createCoffee(null);

        update(t2[0], t2[1], edited(groceries, receiptJson(a), "[]"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.transactionId").value(t1[0]));

        mvc.perform(get("/api/transactions/" + t2[0]))
                .andExpect(header().string("ETag", t2[1]))
                .andExpect(jsonPath("$.category.slug").value("food_drink"))
                .andExpect(jsonPath("$.receiptId").doesNotExist());
        mvc.perform(get("/api/transactions/" + t1[0])).andExpect(jsonPath("$.receiptId").value(a.toString()));
    }

    @Test
    void concurrentLinksOfOneReceiptGiveOne200AndOne409() throws Exception {
        UUID receipt = receipt();
        String[] t1 = createCoffee(null);
        String[] t2 = createCoffee(null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (String[] t : List.of(t1, t2)) {
                results.add(pool.submit(() -> {
                    start.await();
                    return update(t[0], t[1], edited(foodDrink, receiptJson(receipt), "[]"))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : results) {
                statuses.add(f.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void staleVersionGives412AndChangesNothing() throws Exception {
        String[] created = createCoffee(null);
        update(created[0], created[1], edited(foodDrink, "", "[]")).andExpect(status().isOk());

        // A second tab still holding the first version.
        update(created[0], created[1], edited(groceries, "", "[]"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.message").value("This transaction was changed since you opened it."));

        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(jsonPath("$.category.slug").value("food_drink"));
    }

    @Test
    void missingIfMatchGives428() throws Exception {
        String[] created = createCoffee(null);

        update(created[0], null, edited(groceries, "", "[]"))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(get("/api/transactions/" + created[0]))
                .andExpect(jsonPath("$.category.slug").value("food_drink"));
    }

    @Test
    void editKeepsTheListInTransactionDateOrder() throws Exception {
        String[] coffee = createCoffee(null);
        mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content("""
                        {"occurredOn":"2026-12-10","merchant":"Bakery","totalAmount":"2","currency":"EGP",
                         "categoryId":"%s"}""".formatted(foodDrink)))
                .andExpect(status().isCreated());

        // Coffee moves from 11 Dec to 9 Dec: now older than the bakery.
        update(coffee[0], coffee[1], edited(foodDrink, "", "[]")).andExpect(status().isOk());

        mvc.perform(get("/api/transactions"))
                .andExpect(jsonPath("$.items[0].merchant").value("Bakery"))
                .andExpect(jsonPath("$.items[1].merchant").value("Bean There Cafe"));
    }

    // --- Delete ---

    @Test
    void deleteRemovesTheTransactionAndItsItemsAndKeepsTheReceipt() throws Exception {
        UUID receipt = receipt();
        String[] created = createCoffee(receipt);

        mvc.perform(delete("/api/transactions/" + created[0])).andExpect(status().isNoContent());

        mvc.perform(get("/api/transactions/" + created[0])).andExpect(status().isNotFound());
        mvc.perform(get("/api/transactions")).andExpect(jsonPath("$.items", hasSize(0)));
        assertThat(jdbc.sql("select count(*) from transaction_items").query(Long.class).single()).isZero();
        mvc.perform(get("/api/receipts/" + receipt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction").doesNotExist());

        // The receipt can be logged again.
        createCoffee(receipt);
    }

    @Test
    void deletingTwiceGives404() throws Exception {
        String[] created = createCoffee(null);
        mvc.perform(delete("/api/transactions/" + created[0])).andExpect(status().isNoContent());
        mvc.perform(delete("/api/transactions/" + created[0])).andExpect(status().isNotFound());
    }

    @Test
    void editingADeletedTransactionGives404() throws Exception {
        String[] created = createCoffee(null);
        mvc.perform(delete("/api/transactions/" + created[0])).andExpect(status().isNoContent());

        update(created[0], created[1], edited(foodDrink, "", "[]")).andExpect(status().isNotFound());
    }
}
