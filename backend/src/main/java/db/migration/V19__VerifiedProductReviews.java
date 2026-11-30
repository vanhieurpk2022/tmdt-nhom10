package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import static db.migration.SchemaChanges.*;

/** Giữ nguyên các đánh giá cũ; chỉ đánh giá mới có liên kết với sản phẩm đã mua. */
public class V19__VerifiedProductReviews extends BaseJavaMigration {
    @Override public void migrate(Context context) throws Exception {
        var db = context.getConnection();
        column(db, "review", "order_item_id", "BIGINT NULL");
        execute(db, "ALTER TABLE review MODIFY COLUMN comment TEXT NULL");
        index(db, "review", "uk_review_order_item", "order_item_id", true);
        foreignKey(db, "review", "fk_review_order_item", "FOREIGN KEY (order_item_id) REFERENCES order_item(id)");
    }
}
