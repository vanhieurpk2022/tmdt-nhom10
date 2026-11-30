package db.migration;

import org.flywaydb.core.api.migration.*;
import static db.migration.SchemaChanges.*;

public class V14__MultiFactoryCheckout extends BaseJavaMigration {
    @Override public void migrate(Context context) throws Exception {
        var db = context.getConnection();
        execute(db, """
            CREATE TABLE IF NOT EXISTS checkout_group (
                id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL,
                checkout_key VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
                checkout_fingerprint VARCHAR(64) NOT NULL, payment_method VARCHAR(16) NOT NULL,
                subtotal_vnd BIGINT NOT NULL, shipping_vnd BIGINT NOT NULL,
                discount_vnd BIGINT NOT NULL, total_vnd BIGINT NOT NULL,
                applied_voucher_id BIGINT NULL, voucher_released BOOLEAN NOT NULL DEFAULT FALSE,
                created_at DATETIME(6) NOT NULL)
            """);
        index(db, "checkout_group", "uk_checkout_group_key", "user_id, checkout_key", true);
        foreignKey(db, "checkout_group", "fk_checkout_group_user", "FOREIGN KEY (user_id) REFERENCES user(id)");
        foreignKey(db, "checkout_group", "fk_checkout_group_voucher", "FOREIGN KEY (applied_voucher_id) REFERENCES vouchers(id)");
        column(db, "orders", "checkout_group_id", "BIGINT NULL");
        column(db, "orders", "factory_id", "BIGINT NULL");
        index(db, "orders", "uk_checkout_group_factory", "checkout_group_id, factory_id", true);
        foreignKey(db, "orders", "fk_order_checkout_group", "FOREIGN KEY (checkout_group_id) REFERENCES checkout_group(id)");
        foreignKey(db, "orders", "fk_order_factory", "FOREIGN KEY (factory_id) REFERENCES factory(id)");
    }
}
