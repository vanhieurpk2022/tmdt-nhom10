package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;

/** Chỉ chuyển đơn COD chưa xử lý; không viết lại giao dịch hay doanh thu lịch sử. */
public class V16__SplitPendingLegacyFactoryOrders extends BaseJavaMigration {
    @Override public void migrate(Context context) throws Exception {
        Connection db = context.getConnection();
        boolean ownTransaction = db.getAutoCommit();
        if (ownTransaction) db.setAutoCommit(false);
        try {
            List<Long> ids = new ArrayList<>();
            try (var statement = db.createStatement(); var rows = statement.executeQuery("""
                SELECT o.id FROM orders o
                WHERE o.checkout_group_id IS NULL AND o.factory_id IS NULL
                  AND o.status = 'PENDING' AND o.payment_method = 'COD'
                  AND (o.payment_status IS NULL OR o.payment_status = 'PENDING')
                  AND o.paid_attempt_id IS NULL AND o.stock_held = FALSE AND o.stock_restored_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM payment_attempt a WHERE a.order_id = o.id)
                  AND NOT EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.id)
                  AND NOT EXISTS (SELECT 1 FROM support_ticket t WHERE t.order_id = o.id)
                  AND NOT EXISTS (SELECT 1 FROM vouchers v WHERE v.order_id = o.id)
                  AND (SELECT COUNT(DISTINCT p.factory_id) FROM order_item i
                       JOIN product p ON p.id = i.product_id WHERE i.order_id = o.id) > 1
                ORDER BY o.id
                """)) {
                while (rows.next()) ids.add(rows.getLong(1));
            }
            for (long id : ids) split(db, id);
            if (ownTransaction) db.commit();
        } catch (Exception ex) {
            if (ownTransaction) db.rollback();
            throw ex;
        } finally {
            if (ownTransaction) db.setAutoCommit(true);
        }
    }

    private void split(Connection db, long id) throws Exception {
        Source source;
        try (var statement = db.prepareStatement("""
            SELECT o.*, v.factory_id AS voucher_factory_id FROM orders o
            LEFT JOIN vouchers v ON v.id = o.applied_voucher_id WHERE o.id = ? FOR UPDATE
            """)) {
            statement.setLong(1,id);
            try (var row = statement.executeQuery()) {
                if (!row.next() || row.getObject("checkout_group_id") != null) return;
                source = new Source(id,row.getLong("user_id"),money(row,"subtotal_price"),money(row,"shipping_fee"),
                    money(row,"discount_amount"),money(row,"total_price"),(Long) row.getObject("applied_voucher_id"),
                    (Long) row.getObject("voucher_factory_id"),row.getString("checkout_key"),
                    row.getString("checkout_fingerprint"),row.getTimestamp("created_at"));
                if (row.getObject("payable_amount_vnd") != null && row.getLong("payable_amount_vnd") != source.total()) {
                    throw new SQLException("Legacy order " + id + " has inconsistent payable amount");
                }
            }
        }
        // Dùng giá đã chốt trong đơn, không lấy giá bán hay phí vận chuyển hiện tại.
        SortedMap<Long,Long> subtotals = new TreeMap<>();
        try (var statement = db.prepareStatement("""
            SELECT p.factory_id,i.quantity,i.unit_price FROM order_item i
            LEFT JOIN product p ON p.id = i.product_id WHERE i.order_id = ? ORDER BY i.id
            """)) {
            statement.setLong(1,id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    Long factory = (Long) rows.getObject("factory_id");
                    int quantity = rows.getInt("quantity");
                    if (factory == null || quantity <= 0) throw new SQLException("Invalid legacy order item: " + id);
                    subtotals.merge(factory,Math.multiplyExact(money(rows,"unit_price"),quantity),Math::addExact);
                }
            }
        }
        if (subtotals.size() < 2) return;
        long subtotal = subtotals.values().stream().reduce(0L,Math::addExact);
        if (subtotal <= 0 || subtotal != source.subtotal() || source.discount() > subtotal
                || Math.addExact(subtotal - source.discount(),source.shipping()) != source.total()) {
            throw new SQLException("Legacy order " + id + " has inconsistent totals");
        }
        List<Long> factories = List.copyOf(subtotals.keySet());
        validateInventoryFactories(db,id,new HashSet<>(factories));
        List<Long> discountWeights = factories.stream().map(factory -> source.voucherFactory() == null
            || source.voucherFactory().equals(factory) ? subtotals.get(factory) : 0L).toList();
        long eligible = discountWeights.stream().reduce(0L,Math::addExact);
        if (source.discount() > eligible) throw new SQLException("Invalid legacy voucher allocation: " + id);
        long[] discounts = allocate(source.discount(),discountWeights);
        long[] shipping = allocate(source.shipping(),List.copyOf(subtotals.values()));
        String fingerprint = source.fingerprint() == null
            ? HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("legacy-order:" + id).getBytes(StandardCharsets.UTF_8)))
            : source.fingerprint();
        long group = createGroup(db,source,fingerprint);
        List<Long> children = new ArrayList<>(List.of(id));
        for (int i = 1; i < factories.size(); i++) children.add(copyOrder(db,id));
        for (int i = 0; i < factories.size(); i++) {
            long factory = factories.get(i), child = children.get(i), partSubtotal = subtotals.get(factory);
            Long voucher = source.voucherFactory() == null || source.voucherFactory().equals(factory) ? source.voucher() : null;
            try (var statement = db.prepareStatement("""
                UPDATE orders SET checkout_group_id=?,factory_id=?,subtotal_price=?,shipping_fee=?,discount_amount=?,
                    total_price=?,payable_amount_vnd=?,applied_voucher_id=?,checkout_fingerprint=?,payment_status='PENDING'
                WHERE id=?
                """)) {
                long total = Math.addExact(partSubtotal - discounts[i],shipping[i]);
                statement.setLong(1,group); statement.setLong(2,factory); statement.setLong(3,partSubtotal);
                statement.setLong(4,shipping[i]); statement.setLong(5,discounts[i]); statement.setLong(6,total);
                statement.setLong(7,total); statement.setObject(8,voucher); statement.setString(9,fingerprint);
                statement.setLong(10,child); statement.executeUpdate();
            }
            // Chuyển các dòng hàng và phiếu xuất kho sang đúng đơn; tuyệt đối không trừ/nhập kho lần nữa.
            move(db,"UPDATE order_item i JOIN product p ON p.id=i.product_id SET i.order_id=? WHERE i.order_id=? AND p.factory_id=?",child,id,factory);
            move(db,"UPDATE inventory_allocation a JOIN product_mil v ON v.id=a.product_mil_id JOIN product p ON p.id=v.product_id SET a.order_id=? WHERE a.order_id=? AND p.factory_id=?",child,id,factory);
            move(db,"UPDATE mixing_inventory_allocation a JOIN product p ON p.id=a.product_id SET a.order_id=? WHERE a.order_id=? AND p.factory_id=?",child,id,factory);
        }
        try (var statement = db.prepareStatement("""
            INSERT INTO payment_event(event_key,order_id,type,status,created_at)
            VALUES (?,?,'LEGACY_ORDER_SPLIT','RECORDED',UTC_TIMESTAMP(6))
            """)) {
            statement.setString(1,"legacy-order-split:" + id); statement.setLong(2,id); statement.executeUpdate();
        }
    }

    private long createGroup(Connection db, Source source, String fingerprint) throws SQLException {
        try (var statement = db.prepareStatement("""
            INSERT INTO checkout_group(user_id,checkout_key,checkout_fingerprint,payment_method,subtotal_vnd,
                shipping_vnd,discount_vnd,total_vnd,applied_voucher_id,voucher_released,created_at)
            VALUES (?,?,?,'COD',?,?,?,?,?,FALSE,?)
            """,Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1,source.user()); statement.setString(2,source.key() == null ? "legacy-order-" + source.id() : source.key());
            statement.setString(3,fingerprint); statement.setLong(4,source.subtotal()); statement.setLong(5,source.shipping());
            statement.setLong(6,source.discount()); statement.setLong(7,source.total()); statement.setObject(8,source.voucher());
            statement.setTimestamp(9,source.createdAt()); statement.executeUpdate();
            return generatedId(statement);
        }
    }

    private long copyOrder(Connection db, long source) throws SQLException {
        try (var statement = db.prepareStatement("""
            INSERT INTO orders(user_id,status,payment_method,payment_status,subtotal_price,shipping_fee,discount_amount,
                total_price,payable_amount_vnd,platform_fee_rate,recipient_name,phone_number,shipping_address,note,
                expected_delivery_at,created_at,stock_held)
            SELECT user_id,status,payment_method,payment_status,subtotal_price,shipping_fee,discount_amount,
                total_price,payable_amount_vnd,platform_fee_rate,recipient_name,phone_number,shipping_address,note,
                expected_delivery_at,created_at,FALSE FROM orders WHERE id=?
            """,Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1,source); statement.executeUpdate(); return generatedId(statement);
        }
    }

    private void validateInventoryFactories(Connection db, long order, Set<Long> factories) throws SQLException {
        try (var statement = db.prepareStatement("""
            SELECT p.factory_id FROM inventory_allocation a
            LEFT JOIN product_mil v ON v.id=a.product_mil_id LEFT JOIN product p ON p.id=v.product_id WHERE a.order_id=?
            UNION ALL SELECT p.factory_id FROM mixing_inventory_allocation a
            LEFT JOIN product p ON p.id=a.product_id WHERE a.order_id=?
            """)) {
            statement.setLong(1,order); statement.setLong(2,order);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) if (!factories.contains((Long) rows.getObject(1))) {
                    throw new SQLException("Invalid inventory allocation for legacy order " + order);
                }
            }
        }
    }

    private void move(Connection db, String sql, long child, long source, long factory) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            statement.setLong(1,child); statement.setLong(2,source); statement.setLong(3,factory); statement.executeUpdate();
        }
    }

    private long generatedId(PreparedStatement statement) throws SQLException {
        try (var keys = statement.getGeneratedKeys()) {
            if (!keys.next()) throw new SQLException("Missing generated legacy checkout ID");
            return keys.getLong(1);
        }
    }

    private long money(ResultSet row, String column) throws SQLException {
        BigDecimal value = row.getBigDecimal(column);
        long amount = value == null ? 0 : value.longValueExact();
        if (amount < 0) throw new SQLException("Negative legacy order amount");
        return amount;
    }

    // Chia theo tỷ trọng; phần lẻ 1 đồng được cấp theo số dư lớn nhất, hòa thì theo mã xưởng.
    private long[] allocate(long amount, List<Long> weights) {
        long[] result = new long[weights.size()];
        if (amount == 0) return result;
        BigInteger sum = weights.stream().map(BigInteger::valueOf).reduce(BigInteger.ZERO,BigInteger::add);
        BigInteger[] remainders = new BigInteger[weights.size()];
        long allocated = 0;
        for (int i = 0; i < weights.size(); i++) {
            var share = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(weights.get(i))).divideAndRemainder(sum);
            result[i] = share[0].longValueExact(); remainders[i] = share[1]; allocated = Math.addExact(allocated,result[i]);
        }
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < weights.size(); i++) indices.add(i);
        indices.sort(Comparator.<Integer,BigInteger>comparing(i -> remainders[i]).reversed().thenComparingInt(i -> i));
        for (int i = 0; i < amount - allocated; i++) result[indices.get(i)]++;
        return result;
    }

    private record Source(long id, long user, long subtotal, long shipping, long discount, long total,
                          Long voucher, Long voucherFactory, String key, String fingerprint, Timestamp createdAt) {}
}
