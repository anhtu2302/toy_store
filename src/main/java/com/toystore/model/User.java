package com.toystore.model;

import com.toystore.model.embedded.Address;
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
@Document(collection = "users")
public class User {
    @Id
    private String id;
    @Field("user_code")
    private String userCode;
    @Indexed(unique = true)
    private String username;
    private String password;
    @Field("full_name")
    private String fullName;
    private String gender;
    @Field("birth_year")
    private Integer birthYear;
    @Indexed(unique = true)
    private String email;
    private String phone;
    private String role; // ADMIN, STAFF, CUSTOMER
    private Address address;
    private List<String> wishlist; // list of toy_code
    @Field("created_at")
    private Date createdAt;
    private String status; // ACTIVE, LOCKED
}
