package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.finance.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import com.finance.backend.auth.SignedIn;

/** The transactions and categories API against a real Postgres, migrations included. */
@SignedIn
@SpringBootTest(properties = {"app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test", "app.transactions.default-currency=EGP"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    String foodDrink;

    @BeforeEach
    void clean() {
        jdbc.sql("truncate transactions, receipts cascade").update();
        jdbc.sql("delete from categories where not is_system").update();
        jdbc.sql("update categories set archived_at = null").update();
        foodDrink = jdbc.sql("select id from categories where slug = 'food_drink'").query(String.class).single();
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

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/api/transactions").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String body(String date, String merchant, String total, String receiptId) {
        return body(date, null, merchant, total, receiptId);
    }

    private String body(String date, String time, String merchant, String total, String receiptId) {
        return """
                {"occurredOn":"%s"%s,"merchant":"%s","totalAmount":"%s","currency":"EGP","categoryId":"%s"%s}"""
                .formatted(date, time == null ? "" : ",\"occurredTime\":\"" + time + "\"", merchant, total,
                        foodDrink, receiptId == null ? "" : ",\"receiptId\":\"" + receiptId + "\"");
    }

    @Test
    void listsSeededCategoriesInOrderWithColorAndIcon() throws Exception {
        mvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].slug").value("food_drink"))
                .andExpect(jsonPath("$[0].name").value("Food & drink"))
                .andExpect(jsonPath("$[0].color").value("#F97316"))
                .andExpect(jsonPath("$[0].icon").value("coffee"))
                .andExpect(jsonPath("$[7].slug").value("other"));
    }

    @Test
    void archivedCategoriesAreHiddenAndRefused() throws Exception {
        jdbc.sql("update categories set archived_at = now() where slug = 'food_drink'").update();

        mvc.perform(get("/api/categories")).andExpect(jsonPath("$", hasSize(7)));
        create(body("2026-12-10", "Cafe", "5.00", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.categoryId").value("Choose a category."));
    }

    @Test
    void optionsGiveTheDefaultCurrency() throws Exception {
        mvc.perform(get("/api/transactions/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultCurrency").value("EGP"));
    }

    @Test
    void createsATransactionWithItemsLinkedToAReceipt() throws Exception {
        UUID receipt = receipt();
        String json = """
                {"occurredOn":"2026-12-11","merchant":"Bean There","totalAmount":"5","currency":"egp",
                 "categoryId":"%s","note":"Flat white and a croissant","receiptId":"%s",
                 "items":[{"name":"Flat white","quantity":"1","unitPrice":"3.00"},
                          {"name":"Croissant","quantity":"1.000","unitPrice":"1.5"}]}"""
                .formatted(foodDrink, receipt);

        String response = create(json)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/transactions/")))
                .andExpect(jsonPath("$.occurredOn").value("2026-12-11"))
                .andExpect(jsonPath("$.totalAmount").value("5.00"))
                .andExpect(jsonPath("$.currency").value("EGP"))
                .andExpect(jsonPath("$.category.slug").value("food_drink"))
                .andExpect(jsonPath("$.category.color").value("#F97316"))
                .andExpect(jsonPath("$.receiptId").value(receipt.toString()))
                .andExpect(jsonPath("$.source").value("manual"))
                .andExpect(jsonPath("$.items[1].name").value("Croissant"))
                .andExpect(jsonPath("$.items[1].quantity").value("1"))
                .andExpect(jsonPath("$.items[1].unitPrice").value("1.50"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(response, "$.id");

        // The receipt now shows it was logged.
        mvc.perform(get("/api/receipts"))
                .andExpect(jsonPath("$.items[0].transaction.id").value(id))
                .andExpect(jsonPath("$.items[0].transaction.totalAmount").value("5.00"))
                .andExpect(jsonPath("$.items[0].transaction.currency").value("EGP"));
        mvc.perform(get("/api/receipts/" + receipt))
                .andExpect(jsonPath("$.transaction.id").value(id));
    }

    @Test
    void unloggedReceiptHasNoTransactionField() throws Exception {
        receipt();
        mvc.perform(get("/api/receipts"))
                .andExpect(jsonPath("$.items[0].transaction").doesNotExist());
    }

    @Test
    void clientCannotChooseTheSource() throws Exception {
        create(body("2026-12-11", "Cafe", "1", null).replace("}", ",\"source\":\"receipt_ai\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("manual"));
    }

    @Test
    void invalidFieldsGive400WithEveryFieldError() throws Exception {
        create("""
                {"occurredOn":"2999-01-01","merchant":"","totalAmount":"5.001","currency":"EG",
                 "categoryId":"%s","items":[{"name":"","unitPrice":"0"}]}""".formatted(foodDrink))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Check the highlighted fields."))
                .andExpect(jsonPath("$.fieldErrors.occurredOn").value("Date can't be in the future."))
                .andExpect(jsonPath("$.fieldErrors.merchant").exists())
                .andExpect(jsonPath("$.fieldErrors.totalAmount").exists())
                .andExpect(jsonPath("$.fieldErrors.currency").value("Unknown currency."))
                .andExpect(jsonPath("$.fieldErrors['items[0].name']").exists())
                .andExpect(jsonPath("$.fieldErrors['items[0].unitPrice']").exists());

        assertThat(jdbc.sql("select count(*) from transactions").query(Long.class).single()).isZero();
    }

    @Test
    void unknownCategoryOrReceiptGive400() throws Exception {
        create(body("2026-12-11", "Cafe", "1", UUID.randomUUID().toString())
                .replace(foodDrink, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.categoryId").value("Choose a category."))
                .andExpect(jsonPath("$.fieldErrors.receiptId").value("This receipt no longer exists."));
    }

    @Test
    void unreadableJsonGives400() throws Exception {
        create("{not json").andExpect(status().isBadRequest());
    }

    @Test
    void secondTransactionForTheSameReceiptGives409WithTheFirstId() throws Exception {
        UUID receipt = receipt();
        String first = create(body("2026-12-11", "Cafe", "5", receipt.toString()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        create(body("2026-12-11", "Cafe again", "6", receipt.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This receipt already has a transaction."))
                .andExpect(jsonPath("$.transactionId").value((String) JsonPath.read(first, "$.id")));
    }

    @Test
    void databaseAllowsOnlyOneTransactionPerReceipt() {
        UUID receipt = receipt();
        String insert = "insert into transactions (id, occurred_on, merchant, total_amount, currency, category_id,"
                + " receipt_id, created_at, updated_at) values (:id, current_date, 'x', 1, 'EGP', :cat::uuid,"
                + " :receipt, now(), now())";
        jdbc.sql(insert).param("id", UUID.randomUUID()).param("cat", foodDrink).param("receipt", receipt).update();

        assertThatThrownBy(() -> jdbc.sql(insert).param("id", UUID.randomUUID()).param("cat", foodDrink)
                .param("receipt", receipt).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingALoggedReceiptKeepsTheTransaction() throws Exception {
        UUID receipt = receipt();
        create(body("2026-12-11", "Cafe", "5", receipt.toString())).andExpect(status().isCreated());

        mvc.perform(delete("/api/receipts/" + receipt)).andExpect(status().isNoContent());

        mvc.perform(get("/api/transactions"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].receiptId").doesNotExist());
    }

    @Test
    void categoryInUseCannotBeDeleted() throws Exception {
        create(body("2026-12-11", "Cafe", "5", null)).andExpect(status().isCreated());

        assertThatThrownBy(() -> jdbc.sql("delete from categories where slug = 'food_drink'").update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listsNewestTransactionDateFirstAcrossPages() throws Exception {
        create(body("2026-12-01", "Oldest", "1", null)).andExpect(status().isCreated());
        create(body("2026-12-10", "Newest", "2", null)).andExpect(status().isCreated());
        create(body("2026-12-05", "Middle", "3", null)).andExpect(status().isCreated());

        String page1 = mvc.perform(get("/api/transactions").param("pageSize", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].merchant").value("Newest"))
                .andExpect(jsonPath("$.items[1].merchant").value("Middle"))
                .andExpect(jsonPath("$.items[1].totalAmount").value("3.00"))
                .andExpect(jsonPath("$.nextPageToken").exists())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/transactions").param("pageSize", "2")
                        .param("pageToken", (String) JsonPath.read(page1, "$.nextPageToken")))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].merchant").value("Oldest"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void savesAndReturnsTheTimeOnlyWhenGiven() throws Exception {
        create(body("2026-12-11", "14:32", "Cafe", "5", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurredTime").value("14:32"));
        // Stored as the wall-clock time sent, whatever the server's or JDBC's time zone.
        assertThat(jdbc.sql("select occurred_time::text from transactions").query(String.class).single())
                .isEqualTo("14:32:00");
        create(body("2026-12-11", "Kiosk", "5", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.occurredTime").doesNotExist());
        create(body("2026-12-11", "25:00", "Cafe", "5", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.occurredTime").value("Enter a valid time."));
    }

    @Test
    void listsLatestTimeFirstWithinADayAndUnknownTimesLastAcrossPages() throws Exception {
        create(body("2026-12-10", "NoTime", "1", null)).andExpect(status().isCreated());
        create(body("2026-12-10", "08:15", "Morning", "1", null)).andExpect(status().isCreated());
        create(body("2026-12-10", "21:40", "Evening", "1", null)).andExpect(status().isCreated());
        create(body("2026-12-10", "00:00", "Midnight", "1", null)).andExpect(status().isCreated());
        create(body("2026-12-11", "07:00", "NextDay", "1", null)).andExpect(status().isCreated());

        List<String> merchants = new ArrayList<>();
        String token = null;
        do {
            var request = get("/api/transactions").param("pageSize", "2");
            if (token != null) {
                request.param("pageToken", token);
            }
            String page = mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse()
                    .getContentAsString();
            merchants.addAll(JsonPath.read(page, "$.items[*].merchant"));
            List<String> next = JsonPath.read(page, "$..nextPageToken");
            token = next.isEmpty() ? null : next.get(0);
        } while (token != null);

        // An unknown time sorts as midnight; the tie with 00:00 goes to the newest entry.
        assertThat(merchants).containsExactly("NextDay", "Evening", "Morning", "Midnight", "NoTime");
    }

    @Test
    void badPagingGives400() throws Exception {
        mvc.perform(get("/api/transactions").param("pageToken", "garbage"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid page token."));
        mvc.perform(get("/api/transactions").param("pageSize", "0"))
                .andExpect(status().isBadRequest());
    }
}
