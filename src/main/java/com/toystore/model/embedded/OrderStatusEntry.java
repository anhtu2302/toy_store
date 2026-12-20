package com.toystore.model.embedded;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.Date;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderStatusEntry {
    @Field("from_status")
    private String fromStatus;
    @Field("to_status")
    private String toStatus;
    @Field("changed_by")
    private String changedBy;
    @Field("changed_at")
    private Date changedAt;
    private String note;
}
