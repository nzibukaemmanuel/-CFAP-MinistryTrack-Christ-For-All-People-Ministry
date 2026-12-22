package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class FinanceDtos {
    private FinanceDtos() { }

    public record CategoryDto(UUID id, String name, boolean active) { }

    public record BudgetForm(@NotNull @DecimalMin(value = "0.00") @Digits(integer = 13, fraction = 2) BigDecimal requestedAmount,
                             @NotBlank @Size(max = 4000) String justification) { }

    public record BudgetDecision(@NotNull Outcome outcome, @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal approvedAmount,
                                 @Size(max = 4000) String comments) {
        public enum Outcome { APPROVE, REJECT }
    }

    public record ExpenditureForm(@NotNull UUID categoryId, @NotNull @DecimalMin(value = "0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
                                  @NotNull @PastOrPresent LocalDate spentOn, @NotBlank @Size(max = 1000) String description,
                                  @Size(max = 120) String paymentReference, @Size(max = 2000) String overspendExplanation) { }

    public record VoidRequest(@NotBlank @Size(max = 1000) String reason) { }

    public record BudgetDto(UUID id, UUID activityId, String activityTitle, UUID ministryId, String ministryName, BigDecimal requestedAmount,
                            BigDecimal approvedAmount, String status, String justification, String decisionComments, PersonRef requestedBy,
                            PersonRef decidedBy, Instant decidedAt, Instant createdAt, Capabilities can) { }

    /** What the caller may do with this budget right now; the server re-checks every action. */
    public record Capabilities(boolean edit, boolean submit, boolean decide) { }

    public record ExpenditureDto(UUID id, UUID budgetId, UUID categoryId, String categoryName, BigDecimal amount, LocalDate spentOn,
                                 String description, String paymentReference, String overspendExplanation, PersonRef recordedBy,
                                 Instant recordedAt, boolean voided, Instant voidedAt, PersonRef voidedBy, String voidReason, boolean canVoid,
                                 String receiptName, boolean canAttachReceipt) { }

    public record ActivityFinance(String currency, UUID activityId, String activityTitle, BigDecimal estimatedBudget, List<BudgetDto> budgets,
                                  BigDecimal approved, BigDecimal spent, BigDecimal remaining, boolean overspent, List<ExpenditureDto> expenditures,
                                  boolean canRequestBudget, boolean canRecordExpenditure) { }

    public record Row(UUID activityId, String activityTitle, String activityStatus, BigDecimal approved, BigDecimal spent, BigDecimal remaining, boolean overspent) { }

    public record MinistryFinance(String currency, UUID ministryId, String ministryName, BigDecimal approved, BigDecimal spent,
                                  BigDecimal remaining, List<Row> activities) { }
}
