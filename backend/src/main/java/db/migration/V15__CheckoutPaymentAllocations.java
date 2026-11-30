package db.migration;

import org.flywaydb.core.api.migration.*;
import static db.migration.SchemaChanges.*;

public class V15__CheckoutPaymentAllocations extends BaseJavaMigration {
    @Override public void migrate(Context context) throws Exception {
        var db = context.getConnection();
        column(db, "payment_attempt", "checkout_group_id", "BIGINT NULL");
        index(db, "payment_attempt", "ix_payment_group", "checkout_group_id, id", false);
        foreignKey(db, "payment_attempt", "fk_attempt_checkout_group", "FOREIGN KEY (checkout_group_id) REFERENCES checkout_group(id)");
        execute(db, """
            CREATE TABLE IF NOT EXISTS payment_allocation (id BIGINT AUTO_INCREMENT PRIMARY KEY,
                attempt_id BIGINT NOT NULL, order_id BIGINT NOT NULL, amount_vnd BIGINT NOT NULL)
            """);
        index(db, "payment_allocation", "uk_payment_allocation", "attempt_id, order_id", true);
        index(db, "payment_allocation", "ix_allocation_order", "order_id, attempt_id", false);
        foreignKey(db, "payment_allocation", "fk_payment_allocation_attempt", "FOREIGN KEY (attempt_id) REFERENCES payment_attempt(id)");
        foreignKey(db, "payment_allocation", "fk_payment_allocation_order", "FOREIGN KEY (order_id) REFERENCES orders(id)");
        execute(db, """
            INSERT INTO payment_allocation (attempt_id, order_id, amount_vnd)
            SELECT a.id,a.order_id,a.amount_vnd FROM payment_attempt a WHERE a.checkout_group_id IS NULL
              AND NOT EXISTS (SELECT 1 FROM payment_allocation p WHERE p.attempt_id=a.id AND p.order_id=a.order_id)
            """);
        if (hasForeignKey(db, "refund", "fk_refund_payment_order")) execute(db, "ALTER TABLE refund DROP FOREIGN KEY fk_refund_payment_order");
        foreignKey(db, "refund", "fk_refund_payment_allocation",
            "FOREIGN KEY (payment_attempt_id, order_id) REFERENCES payment_allocation(attempt_id, order_id)");
    }
}
