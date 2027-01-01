package com.friendlyeshop.order.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class OrderTimelineMigrationIntegrationTest {

    private static final String ORDER_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

    private static final String PRODUCT_ID = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Test
    void migratesLegacyRowsAndEnforcesNewTimelineSchema() throws Exception {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion("4"))
                .load()
                .migrate();
        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO orders (id, tenant_id, status, total, currency, created_at)
                    VALUES ('%s', '%s', 'PENDING', 10.00, 'ARS', NOW())
                    """.formatted(ORDER_ID, PRODUCT_ID));
            statement.executeUpdate("""
                    INSERT INTO order_items (order_id, product_id, quantity, unit_price, currency)
                    VALUES ('%s', '%s', 1, 10.00, 'ARS')
                    """.formatted(ORDER_ID, PRODUCT_ID));
        }

        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            var order = statement.executeQuery("""
                    SELECT status, order_number, buyer_account_id, version,
                           delivery_street, delivery_notes
                    FROM orders WHERE id = '%s'
                    """.formatted(ORDER_ID));
            assertThat(order.next()).isTrue();
            assertThat(order.getString("status")).isEqualTo("PLACED");
            assertThat(order.getLong("order_number")).isEqualTo(1L);
            assertThat(order.getObject("buyer_account_id")).isNotNull();
            assertThat(order.getLong("version")).isZero();
            assertThat(order.getString("delivery_street")).isNull();
            assertThat(order.getString("delivery_notes")).isNull();

            var item = statement.executeQuery("""
                    SELECT name FROM order_items WHERE order_id = '%s'
                    """.formatted(ORDER_ID));
            assertThat(item.next()).isTrue();
            assertThat(item.getString("name")).isEqualTo("");

            var timeline = statement.executeQuery("""
                    SELECT event_type, actor_role FROM order_timeline WHERE order_id = '%s'
                    """.formatted(ORDER_ID));
            assertThat(timeline.next()).isTrue();
            assertThat(timeline.getString("event_type")).isEqualTo("PLACED");
            assertThat(timeline.getString("actor_role")).isEqualTo("BUYER");
            assertThat(timeline.next()).isFalse();

            var sequence = statement.executeQuery("SELECT nextval('order_number_seq')");
            assertThat(sequence.next()).isTrue();
            assertThat(sequence.getLong(1)).isEqualTo(2L);

            assertInsertFails(statement, """
                    INSERT INTO orders (id, tenant_id, status, total, currency, order_number,
                                        buyer_account_id, created_at)
                    VALUES ('%s', '%s', 'PLACED', 10.00, 'ARS', 1, '%s', NOW())
                    """.formatted(
                    "cccccccc-cccc-cccc-cccc-cccccccccccc", PRODUCT_ID, PRODUCT_ID));
            assertInsertFails(statement, """
                    INSERT INTO order_timeline (order_id, event_type, occurred_at, actor_role)
                    VALUES ('%s', 'PLACED', NOW(), 'SELLER')
                    """.formatted(ORDER_ID));
            assertInsertFails(statement, """
                    INSERT INTO order_timeline (order_id, event_type, occurred_at, actor_role)
                    VALUES ('%s', 'BOGUS', NOW(), 'SELLER')
                    """.formatted(ORDER_ID));
            assertInsertFails(statement, """
                    INSERT INTO order_timeline (order_id, event_type, occurred_at, actor_role)
                    VALUES ('%s', 'SHIPPED', NOW(), 'ADMIN')
                    """.formatted(ORDER_ID));
            assertInsertFails(statement, """
                    UPDATE orders SET status = 'PENDING' WHERE id = '%s'
                    """.formatted(ORDER_ID));
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private static void assertInsertFails(Statement statement, String sql) {
        assertThatThrownBy(() -> statement.executeUpdate(sql))
                .isInstanceOf(SQLException.class);
    }
}
