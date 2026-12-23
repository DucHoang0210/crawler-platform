package com.dev.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "products",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_products_sku",
                        columnNames = "sku"
                )
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Product {

    @Id
    @GeneratedValue(
            strategy = GenerationType.IDENTITY
    )
    private Long id;


    @Column(
            name = "sku",
            nullable = false,
            length = 100
    )
    private String sku;


    @Column(
            name = "product_name",
            nullable = false,
            length = 255
    )
    private String productName;


    @Column(
            name = "own_price",
            nullable = false,
            precision = 19,
            scale = 2
    )
    private BigDecimal ownPrice;


    @Column(
            name = "created_at",
            nullable = false
    )
    private LocalDateTime createdAt;


    @Column(
            name = "updated_at",
            nullable = false
    )
    private LocalDateTime updatedAt;


    /** true: mỗi lần cào sẽ tự tìm sản phẩm này trên mọi trang bán hàng hỗ trợ. */
    @Column(name = "auto_scan", nullable = false)
    @Builder.Default
    private boolean autoScan = true;

    /** NEW hoặc USED. */
    @Column(name = "item_condition", nullable = false, length = 10)
    @Builder.Default
    private String itemCondition = "NEW";

    /** Nhãn phiên bản đang so sánh; null khi chưa chọn. */
    @Column(name = "compared_version")
    private String comparedVersion;

    /** Lịch sử giá của các trang tự tìm trước mốc này thuộc phiên bản khác. */
    @Column(name = "tracking_since")
    private LocalDateTime trackingSince;

    @Column(name = "last_scanned_at")
    private LocalDateTime lastScannedAt;

    /** Điều người dùng cần biết về lần cào gần nhất, null nếu ổn. */
    @Column(name = "last_scan_message")
    private String lastScanMessage;


    @PrePersist
    protected void onCreate() {

        LocalDateTime now =
                LocalDateTime.now();

        createdAt = now;
        updatedAt = now;
    }


    @PreUpdate
    protected void onUpdate() {

        updatedAt =
                LocalDateTime.now();
    }
}