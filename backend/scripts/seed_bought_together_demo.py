"""Opt-in, labelled wholesale/sampler baskets for demonstrating Apriori.

Preview: python -B backend/scripts/seed_bought_together_demo.py
Apply:   python -B backend/scripts/seed_bought_together_demo.py --apply
Verify:  python -B backend/scripts/seed_bought_together_demo.py --verify

Adds demo orders only. Does not change algorithm thresholds, existing orders,
catalog prices, stock or banking accounts; no payment-provider or email calls.
"""

import argparse
import itertools
import json
import math
import random
import sys
import unicodedata
from collections import Counter, defaultdict
from datetime import date, datetime, time, timedelta
from decimal import Decimal

from seed_dashboard_demo import (
    Mysql, SeedProfile, VN, build_sql, make_payouts, validate_plan, verify, vnd,
)

PROFILE = SeedProfile("DASH-DEMO-BOUGHT-V1", "bought.v1", 360, 5, 0,
                      20261130, True, "Khách demo mua kèm")
MIN_SUPPORT = 0.02
MIN_CONFIDENCE = 0.20
MIN_LIFT = 1.0
# A buffer keeps the demo stable after a moderate number of new unrelated orders.
DEMO_SUPPORT = 0.025
MAX_BUNDLE_SIZE = 16


def load_available_catalog(db):
    rows = db.rows("""
        SELECT JSON_OBJECT('id',v.id,'productId',p.id,'factoryId',f.id,'factory',f.name,
          'name',p.name,'categoryId',p.category_id,'mil',v.mil,
          'price',COALESCE(NULLIF(v.price,0),v.base_price))
        FROM product p JOIN factory f ON f.id=p.factory_id JOIN product_mil v ON v.product_id=p.id
        WHERE (p.product_type='NORMAL' OR p.product_type IS NULL)
          AND (p.status='ACTIVE' OR p.status IS NULL) AND f.factory_status='ACTIVE'
          AND v.is_active=1 AND v.mil>0 AND v.stock_quantity>0
          AND COALESCE(v.base_price,v.price)>0 AND COALESCE(NULLIF(v.price,0),v.base_price)>0
        ORDER BY f.id,p.id,v.mil,v.id;
    """)
    products = {}
    for row in rows:
        row["price"] = vnd(row["price"])
        products.setdefault(row["productId"], row)
    return products


def load_transactions(db):
    rows = db.rows("""
        SELECT DISTINCT JSON_ARRAY(o.id,p.id)
        FROM orders o JOIN order_item i ON i.order_id=o.id JOIN product p ON p.id=i.product_id
        WHERE o.status='DELIVERED' AND o.payment_status='PAID'
          AND (p.product_type='NORMAL' OR p.product_type IS NULL);
    """)
    baskets = defaultdict(set)
    for order_id, product_id in rows:
        baskets[order_id].add(product_id)
    return list(baskets.values())


def mine_rules(baskets, available):
    """Same distinct-basket counts, support, confidence, lift and ranking as BE."""
    if not baskets:
        return {}
    item_counts = Counter()
    pair_counts = Counter()
    for basket in baskets:
        item_counts.update(basket)
        pair_counts.update(itertools.combinations(sorted(basket), 2))
    total = len(baskets)
    minimum = max(3, math.ceil(total * MIN_SUPPORT))
    rules = defaultdict(list)
    for (a, b), together in pair_counts.items():
        if together < minimum:
            continue
        for target, candidate in ((a, b), (b, a)):
            if target not in available or candidate not in available:
                continue
            confidence = together / item_counts[target]
            lift = confidence / (item_counts[candidate] / total)
            if confidence >= MIN_CONFIDENCE and lift > MIN_LIFT:
                rules[target].append({"id": candidate, "count": together,
                                      "support": together/total, "confidence": confidence, "lift": lift})
    return {target: sorted(values, key=lambda r: (-r["confidence"], -r["lift"], r["id"]))
            for target, values in rules.items()}


def make_bundles(catalog):
    by_factory = defaultdict(list)
    for product in catalog.values():
        by_factory[product["factoryId"]].append(product)
    bundles = []
    for fid, products in sorted(by_factory.items()):
        if len(products) < 2:
            continue
        # Keep each sampler within a factory; order by category/name for stable kits.
        products.sort(key=lambda p: (p["categoryId"] or 0,
                      unicodedata.normalize("NFD", p["name"]).casefold(), p["productId"]))
        count = math.ceil(len(products) / MAX_BUNDLE_SIZE)
        size, extra = divmod(len(products), count)
        offset = 0
        for index in range(count):
            length = size + int(index < extra)
            bundles.append({"factoryId": fid, "products": products[offset:offset+length]})
            offset += length
    return bundles


def make_orders(bundles, repeats, cutoff):
    rng = random.Random(PROFILE.random_seed)
    first = date(cutoff.year-PROFILE.years+1, 1, 1)
    last = cutoff.date()-timedelta(days=7)
    span = (last-first).days
    orders = []
    for number, bundle in enumerate(bundles, 1):
        for occurrence in range(repeats):
            # Wholesale sampler orders, with occasional omitted items / varied quantities.
            products = list(bundle["products"])
            if len(products) > 5 and rng.random() < 0.20:
                products.pop(rng.randrange(len(products)))
            items = [(p, 2 if p["price"]<500000 and rng.random()<0.20 else 1) for p in products]
            subtotal = sum(p["price"]*quantity for p, quantity in items)
            discount = vnd(Decimal(subtotal)*rng.choice((0, 0, 3, 5, 10))/100)
            shipping = 0 if subtotal >= 1000000 else 25000
            age = rng.randrange(min(span, 83)+1) if rng.random()<0.30 else rng.randrange(span+1)
            created = datetime.combine(last-timedelta(days=age), time(rng.randint(8,20),rng.randrange(60),rng.randrange(60)))
            delivered = created+timedelta(days=rng.randint(1,4),hours=rng.randint(0,4))
            orders.append({
                "key": f"{PROFILE.prefix}-{number:02d}-{occurrence+1:04d}",
                "factoryId": bundle["factoryId"], "customer": rng.randint(1,PROFILE.customers),
                "created": created, "delivered": delivered, "expected": created+timedelta(days=3),
                "status": "DELIVERED", "cancel": None, "cancelled": None,
                "payment": "PAID", "method": "COD", "items": items,
                "received": delivered, "subtotal": subtotal, "discount": discount,
                "shipping": shipping, "total": subtotal-discount+shipping, "refundAt": None,
                "note": f"{PROFILE.prefix} · DEMO đơn sỉ/bộ trải nghiệm mùi {number:02d}; không giữ/trừ kho.",
            })
    orders.sort(key=lambda o: (o["created"],o["key"]))
    return orders


def print_coverage(catalog, baskets, rules):
    counts = defaultdict(lambda: [0,0])
    for pid, product in catalog.items():
        counts[product["factory"]][0] += 1
        counts[product["factory"]][1] += bool(rules.get(pid))
    print(json.dumps({"validBaskets":len(baskets), "minPairOrders":max(3,math.ceil(len(baskets)*MIN_SUPPORT)),
                      "availableProducts":len(catalog), "productsWithRecommendations":len(rules)},ensure_ascii=False))
    for factory, (total, covered) in counts.items():
        print(json.dumps({"factory":factory,"available":total,"withRecommendations":covered},ensure_ascii=False))
    for pid in (1, 9, 3, 2):
        if pid in catalog and pid in rules:
            print(json.dumps({"productId":pid,"name":catalog[pid]["name"],
                "recommendations":[{"id":r["id"],"name":catalog[r["id"]]["name"]} for r in rules[pid][:4]]},ensure_ascii=False))


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply",action="store_true")
    parser.add_argument("--verify",action="store_true")
    parser.add_argument("--as-of",type=date.fromisoformat,default=datetime.now(VN).date())
    args = parser.parse_args()
    now = datetime.now(VN).replace(tzinfo=None,microsecond=0)
    if args.as_of > now.date():
        parser.error("Không tạo đơn tương lai.")
    cutoff = now if args.as_of == now.date() else datetime.combine(args.as_of,time(23,59,59))
    db = Mysql()
    catalog = load_available_catalog(db)
    baskets = load_transactions(db)
    rules = mine_rules(baskets,catalog)
    existing = int(db.execute(f"SELECT COUNT(*) FROM orders WHERE checkout_key LIKE '{PROFILE.prefix}-%';"))
    if args.verify or existing:
        if existing:
            print(f"Đã có {existing} đơn demo mua kèm, giữ nguyên và không thêm trùng.")
            verify(db,PROFILE)
        print_coverage(catalog,baskets,rules)
        if not rules:
            raise RuntimeError("Chưa có sản phẩm nào đạt điều kiện mua kèm.")
        if existing:
            seeded_targets = {row[0] for row in db.rows(f"""
                SELECT DISTINCT JSON_ARRAY(i.product_id) FROM order_item i
                JOIN orders o ON o.id=i.order_id WHERE o.checkout_key LIKE '{PROFILE.prefix}-%';
            """)}
            by_factory = Counter(p["factoryId"] for pid,p in catalog.items() if pid in seeded_targets)
            missing = [pid for pid in seeded_targets if pid in catalog
                       and len(rules.get(pid,[])) < min(4,by_factory[catalog[pid]["factoryId"]]-1)]
            if missing:
                raise RuntimeError(f"{len(missing)} sản phẩm demo không còn đủ gợi ý; cần kiểm tra độ loãng lịch sử mua chung.")
        return
    bundles = make_bundles(catalog)
    if not bundles or len(bundles)*DEMO_SUPPORT >= 1:
        raise RuntimeError("Không thể lập bộ demo với quy mô này mà giữ nguyên ngưỡng thuật toán.")
    # New pairs must remain above global support after all new baskets are included.
    repeats = math.ceil(DEMO_SUPPORT*len(baskets)/(1-DEMO_SUPPORT*len(bundles)))+1
    target_limits = {p["productId"]:min(4,len(bundle["products"])-1)
                     for bundle in bundles for p in bundle["products"]}
    while True:
        orders = make_orders(bundles,repeats,cutoff)
        projected = baskets+[{p["productId"] for p,_ in o["items"]} for o in orders]
        projected_rules = mine_rules(projected,catalog)
        if all(len(projected_rules.get(pid,[])) >= required for pid,required in target_limits.items()):
            break
        repeats += max(20,math.ceil(repeats*0.10))
        if repeats>10000:
            raise RuntimeError("Không đạt độ phủ mua kèm trong giới hạn seed.")
    payouts = make_payouts(orders,cutoff)
    validate_plan(orders,payouts,cutoff)
    print(f"Kế hoạch: thêm {len(orders)} đơn demo, {len(bundles)} bộ mùi, {PROFILE.customers} khách demo.")
    print_coverage(catalog,projected,projected_rules)
    if not args.apply:
        print("Chưa ghi DB. Thêm --apply để áp dụng; --verify để kiểm tra kết quả.")
        return
    has_factory_column = bool(int(db.execute("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='orders' AND column_name='factory_id';")))
    print("Đang ghi một transaction...",flush=True)
    db.execute(build_sql([],{},orders,payouts,PROFILE,include_factory_id=has_factory_column))
    verify(db,PROFILE)
    actual_baskets = load_transactions(db)
    actual_rules = mine_rules(actual_baskets,catalog)
    print_coverage(catalog,actual_baskets,actual_rules)
    if any(len(actual_rules.get(pid,[])) < required for pid,required in target_limits.items()):
        raise RuntimeError("Độ phủ thực tế không khớp kế hoạch.")
    print("Hoàn tất: lịch sử mua chung đủ điều kiện Apriori, không thay đổi ngưỡng hay thêm kết quả dự phòng.")


if __name__ == "__main__":
    main()
