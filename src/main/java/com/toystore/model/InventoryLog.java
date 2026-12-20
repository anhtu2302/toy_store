package com.toystore.model;

import com.toystore.model.embedded.InventoryLogItem;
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
@Document(collection = "inventory_logs")
public class InventoryLog {
    @Id
    private String id;
    @Field("log_code")
    @Indexed(unique = true)
    private String logCode;
    @Field("action_type")
    private String actionType; // IMPORT
    @Field("created_by")
    private String createdBy; // user_code của người tạo
    @Field("supplier_name")
    private String supplierName;
    private List<InventoryLogItem> items;
    private String note;
    @Field("created_at")
    private Date createdAt;
}
