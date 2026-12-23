package com.dev.repository;

import com.dev.domain.PriceSnapshot;
import com.dev.dto.PricePoint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface PriceSnapshotRepository
        extends JpaRepository<PriceSnapshot, Long> {

    List<PriceSnapshot>
    findByCompetitorListingIdOrderByCrawledAtDesc(
            Long competitorListingId
    );


    /** Chỉ lấy ba cột cần cho biểu đồ, cũ trước mới sau. */
    @Query("""
            select new com.dev.dto.PricePoint(s.competitorListingId, s.effectivePrice, s.crawledAt)
            from PriceSnapshot s, CompetitorListing l, Product p
            where l.id = s.competitorListingId and p.id = l.productId and p.id = :productId
              and s.crawledAt >= :since
              and (l.autoTracked = false or p.trackingSince is null or s.crawledAt >= p.trackingSince)
            order by s.crawledAt
            """)
    List<PricePoint> findPoints(Long productId, LocalDateTime since);
}
