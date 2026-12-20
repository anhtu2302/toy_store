const databaseName = "ToyStoreDB";
const batchId = "recent-activity-v1";
const dayMs = 24 * 60 * 60 * 1000;
const now = new Date();
const targetDb = db.getSiblingDB(databaseName);
if (!targetDb.getCollectionNames().includes("demo_seed_batches")) {
  targetDb.createCollection("demo_seed_batches");
}
const session = db.getMongo().startSession();
let alreadySeeded = false;
let result;

try {
  session.startTransaction({
    readConcern: { level: "snapshot" },
    writeConcern: { w: "majority" }
  });

  const store = session.getDatabase(databaseName);
  if (store.demo_seed_batches.findOne({ _id: batchId })) {
    session.abortTransaction();
    alreadySeeded = true;
  } else {
    if (store.orders.countDocuments({ order_code: { $regex: "^DEMO-RECENT-ORD-" } }) > 0
        || store.reviews.countDocuments({ review_code: { $regex: "^DEMO-RECENT-REV-" } }) > 0) {
      throw new Error("Found demo records without the seed marker; refusing to create duplicates.");
    }

    const customers = store.users.find(
      { role: "CUSTOMER", status: "ACTIVE" },
      { user_code: 1, full_name: 1 }
    ).sort({ user_code: 1 }).toArray();
    const toys = store.toys.find(
      { status: "AVAILABLE" },
      { toy_code: 1, name: 1, base_price: 1, sale_price: 1 }
    ).sort({ toy_code: 1 }).toArray();

    if (customers.length === 0 || toys.length === 0) {
      throw new Error("Active customers and available toys are required to seed demo activity.");
    }

    const existingPairs = new Set(store.reviews.find(
      {},
      { user_code: 1, toy_code: 1 }
    ).toArray().map(review => `${review.user_code}:${review.toy_code}`));
    const reviewPairs = [];
    for (const customer of customers) {
      for (const toy of toys) {
        if (!existingPairs.has(`${customer.user_code}:${toy.toy_code}`)) {
          reviewPairs.push({ customer, toy });
        }
      }
    }

    const totalOrders = 90;
    if (reviewPairs.length > totalOrders) {
      throw new Error("There are more unreviewed customer/product pairs than demo orders.");
    }

    function orderStatus(daysAgo, index) {
      if (daysAgo === 0) return "PENDING";
      if (daysAgo === 1) return "CONFIRMED";
      if (daysAgo <= 4) return index % 3 === 0 ? "SHIPPING" : "COMPLETED";
      const bucket = index % 12;
      if (bucket === 0) return "CANCELLED";
      if (bucket === 1) return "SHIPPING";
      return "COMPLETED";
    }

    function orderHistory(status, userCode, orderDate) {
      const history = [{
        from_status: null,
        to_status: "PENDING",
        changed_by: userCode,
        changed_at: orderDate,
        note: "Tạo đơn demo"
      }];

      if (status === "CANCELLED") {
        history.push({
          from_status: "PENDING",
          to_status: "CANCELLED",
          changed_by: userCode,
          changed_at: new Date(orderDate.getTime() + 60 * 60 * 1000),
          note: "Hủy đơn demo"
        });
        return history;
      }
      if (status === "PENDING") return history;

      history.push({
        from_status: "PENDING",
        to_status: "CONFIRMED",
        changed_by: "STAFF",
        changed_at: new Date(orderDate.getTime() + 60 * 60 * 1000),
        note: "Xác nhận đơn demo"
      });
      if (status === "CONFIRMED") return history;

      history.push({
        from_status: "CONFIRMED",
        to_status: "SHIPPING",
        changed_by: "STAFF",
        changed_at: new Date(orderDate.getTime() + 2 * 60 * 60 * 1000),
        note: "Giao đơn demo"
      });
      if (status === "SHIPPING") return history;

      history.push({
        from_status: "SHIPPING",
        to_status: "COMPLETED",
        changed_by: "STAFF",
        changed_at: new Date(orderDate.getTime() + 4 * 60 * 60 * 1000),
        note: "Hoàn tất đơn demo"
      });
      return history;
    }

    function makeOrder(index, reviewPair, customerList, toyList, createdAt, statusForOrder, historyForOrder) {
      const sequence = index + 1;
      const daysAgo = reviewPair
        ? 20 + (index % 12) * 4
        : (index * 37 + 13) % 90;
      const ageHours = 4 + (index * 17) % 10;
      const orderDate = new Date(createdAt.getTime() - daysAgo * dayMs - ageHours * 60 * 60 * 1000);
      const customer = reviewPair
        ? reviewPair.customer
        : customerList[index % customerList.length];
      const status = reviewPair ? "COMPLETED" : statusForOrder(daysAgo, index);
      const selectedToys = [];

      if (reviewPair) selectedToys.push(reviewPair.toy);
      const itemCount = reviewPair ? 1 + (index % 2) : 1 + (index % 3);
      for (let offset = 0; selectedToys.length < itemCount; offset++) {
        const toy = toyList[(index * 3 + offset * 5 + 1) % toyList.length];
        if (!selectedToys.some(item => item.toy_code === toy.toy_code)) {
          selectedToys.push(toy);
        }
      }

      const items = selectedToys.map((toy, itemIndex) => {
        const price = toy.sale_price && Number(toy.sale_price.toString()) > 0
          ? Number(toy.sale_price.toString())
          : Number(toy.base_price.toString());
        const quantity = 1 + ((index + itemIndex) % 2);
        return {
          toy_code: toy.toy_code,
          toy_name: toy.name,
          quantity,
          unit_price: NumberLong(String(price)),
          sub_total: NumberLong(String(price * quantity)),
          flash_sale: false
        };
      });
      const subtotal = items.reduce(
        (sum, item) => sum + Number(item.sub_total.toString()),
        0
      );
      const shippingFee = subtotal >= 500000 ? 0 : 30000;
      const orderCode = `DEMO-RECENT-ORD-${String(sequence).padStart(3, "0")}`;

      return {
        order_code: orderCode,
        order_date: orderDate,
        status,
        customer: {
          user_code: customer.user_code,
          full_name: customer.full_name,
          phone: "0900000000",
          city: ["TP.HCM", "Hà Nội", "Đà Nẵng", "Cần Thơ"][index % 4],
          shipping_address: "Địa chỉ dữ liệu demo"
        },
        items,
        items_subtotal: NumberLong(String(subtotal)),
        shipping_fee: NumberLong(String(shippingFee)),
        voucher_code: null,
        discount_amount: NumberLong("0"),
        total_amount: NumberLong(String(subtotal + shippingFee)),
        payment_method: "COD",
        payment_status: status === "COMPLETED" ? "PAID" : "UNPAID",
        note: "Dữ liệu demo tổng hợp, không phải giao dịch thật.",
        cancel_reason: status === "CANCELLED" ? "Đơn demo bị hủy" : null,
        status_history: historyForOrder(status, customer.user_code, orderDate)
      };
    }

    const orderDocs = [];
    const reviewOrderCodes = new Map();
    for (let index = 0; index < reviewPairs.length; index++) {
      const order = makeOrder(
        index, reviewPairs[index], customers, toys, now, orderStatus, orderHistory
      );
      orderDocs.push(order);
      reviewOrderCodes.set(
        `${reviewPairs[index].customer.user_code}:${reviewPairs[index].toy.toy_code}`,
        order.order_code
      );
    }
    for (let index = reviewPairs.length; index < totalOrders; index++) {
      orderDocs.push(makeOrder(
        index, null, customers, toys, now, orderStatus, orderHistory
      ));
    }

    const reviewComments = [
      "Đồ chơi đúng mô tả, đóng gói gọn gàng.",
      "Chất lượng tốt, bé nhà mình rất thích.",
      "Màu sắc đẹp, các chi tiết hoàn thiện ổn.",
      "Sản phẩm dùng đúng như mong đợi.",
      "Giao hàng nhanh, trải nghiệm tốt."
    ];
    const reviewDocs = reviewPairs.map((pair, index) => {
      const reviewDate = new Date(
        orderDocs[index].order_date.getTime() + (2 + index % 4) * dayMs
      );
      return {
        review_code: `DEMO-RECENT-REV-${String(index + 1).padStart(3, "0")}`,
        toy_code: pair.toy.toy_code,
        order_code: reviewOrderCodes.get(`${pair.customer.user_code}:${pair.toy.toy_code}`),
        user_code: pair.customer.user_code,
        full_name: pair.customer.full_name,
        rating: [5, 4, 5, 3, 5][index % 5],
        comment: `Đánh giá demo: ${reviewComments[index % reviewComments.length]}`,
        status: "VISIBLE",
        created_at: reviewDate
      };
    });

    store.orders.insertMany(orderDocs);
    if (reviewDocs.length > 0) store.reviews.insertMany(reviewDocs);

    const completedSales = new Map();
    for (const order of orderDocs) {
      if (order.status !== "COMPLETED") continue;
      for (const item of order.items) {
        completedSales.set(
          item.toy_code,
          (completedSales.get(item.toy_code) || 0) + item.quantity
        );
      }
    }
    for (const [toyCode, quantity] of completedSales) {
      store.toys.updateOne(
        { toy_code: toyCode },
        { $inc: { sold_count: quantity } }
      );
    }

    for (const toy of toys) {
      const visibleReviews = store.reviews.find({
        toy_code: toy.toy_code,
        $or: [{ status: "VISIBLE" }, { status: null }]
      }, { rating: 1 }).toArray();
      const average = visibleReviews.length
        ? visibleReviews.reduce((sum, review) => sum + review.rating, 0) / visibleReviews.length
        : 0;
      store.toys.updateOne(
        { toy_code: toy.toy_code },
        { $set: { rating_summary: { average, review_count: visibleReviews.length } } }
      );
    }

    store.demo_seed_batches.insertOne({
      _id: batchId,
      created_at: now,
      period_start: new Date(now.getTime() - 90 * dayMs),
      period_end: now,
      orders_created: orderDocs.length,
      reviews_created: reviewDocs.length
    });
    result = { orders: orderDocs.length, reviews: reviewDocs.length };
    session.commitTransaction();
  }
} catch (error) {
  session.abortTransaction();
  throw error;
} finally {
  session.endSession();
}

if (alreadySeeded) {
  print(`Batch ${batchId} already exists; no changes made.`);
} else {
  printjson({ status: "inserted", period_days: 90, ...result });
}
