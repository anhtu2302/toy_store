package com.toystore.model;

import com.toystore.model.embedded.CustomerSnapshot;
import com.toystore.model.embedded.OrderItem;
import com.toystore.model.embedded.OrderStatusEntry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "orders")
public class Order {
    @Id
    private String id;
    @Field("order_code")
    @Indexed(unique = true)
    private String orderCode;
    @Field("order_date")
    private Date orderDate;
    private String status; // PENDING, CONFIRMED, SHIPPING, COMPLETED, CANCELLED
    private CustomerSnapshot customer; // embedded snapshot
    private List<OrderItem> items;
    @Field("items_subtotal")
    private Long itemsSubtotal;
    @Field("shipping_fee")
    private Long shippingFee;
    @Field("voucher_code")
    private String voucherCode;
    @Field("discount_amount")
    private Long discountAmount;
    @Field("total_amount")
    private Long totalAmount;
    @Field("payment_method")
    private String paymentMethod; // WALLET, COD, VNPAY
    @Field("payment_status")
    private String paymentStatus; // PAID, UNPAID, REFUNDED
    @Field("vnp_txn_no")
    private String vnpTxnNo; // nullable
    private String note;
    @Field("cancel_reason")
    private String cancelReason; // nullable
    @Field("status_history")
    private List<OrderStatusEntry> statusHistory;
}
