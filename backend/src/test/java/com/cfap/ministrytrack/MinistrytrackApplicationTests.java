package com.cfap.ministrytrack;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class MinistrytrackApplicationTests {

    @Autowired JdbcTemplate jdbc;

    @Test
    void contextLoadsAndHibernateValidatesLiquibaseSchema() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog", Integer.class)).isPositive();
    }

    @Test
    void allSpecifiedTablesExist() {
        var expected = java.util.List.of("users", "roles", "permissions", "user_roles", "ministries", "ministry_members",
                "objectives", "performance_indicators", "indicator_measurements", "activity_categories", "activities",
                "activity_objectives", "activity_assignments", "activity_tasks", "activity_progress", "activity_approvals",
                "activity_reports", "report_reviews", "report_attachments", "budgets", "expenditures",
                "attendance_sessions", "attendance_records", "activity_feedback", "outreach_records",
                "notifications", "audit_logs");
        var actual = jdbc.queryForList("SELECT LOWER(table_name) FROM information_schema.tables WHERE LOWER(table_schema) = 'public'", String.class);
        assertThat(actual).containsAll(expected);
    }

    @Test
    void seedDataIsPresent() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM roles", Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ministries", Integer.class)).isGreaterThanOrEqualTo(12); // other tests in the shared context add more
        assertThat(jdbc.queryForObject("SELECT setting_value FROM system_settings WHERE setting_key = 'finance.currency'", String.class)).isEqualTo("RWF");
    }

    @Test
    void administratorHoldsEveryPermissionByDecisionOfTheChurch() {
        var perms = jdbc.queryForList("""
                SELECT p.code FROM role_permissions rp JOIN roles r ON r.id = rp.role_id
                JOIN permissions p ON p.id = rp.permission_id WHERE r.code = 'SYSTEM_ADMIN'""", String.class);
        assertThat(perms).contains("USER_MANAGE", "AUDIT_VIEW")
                .contains("FINANCE_VIEW", "ATTENDANCE_VIEW_INDIVIDUAL", "OUTREACH_SUBMIT", "BUDGET_APPROVE", "EXPORT_DATA", "ANALYTICS_CHURCH");
    }
}
