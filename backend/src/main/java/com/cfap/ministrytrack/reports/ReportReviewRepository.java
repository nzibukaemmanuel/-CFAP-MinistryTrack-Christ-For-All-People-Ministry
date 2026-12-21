package com.cfap.ministrytrack.reports;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportReviewRepository extends JpaRepository<ReportReview, UUID> {
    List<ReportReview> findByReportIdOrderByReviewedAtDesc(UUID reportId);
}
