package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** An amount actually spent. Never deleted: a mistaken entry is voided with a reason and drops out of the totals. */
@Entity
@Table(name = "expenditures")
public class Expenditure {
    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "budget_id") private Budget budget;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "category_id") private ExpenseCategory category;
    private BigDecimal amount;
    private LocalDate spentOn;
    private String description;
    private String paymentReference;
    private String overspendExplanation;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "recorded_by") private User recordedBy;
    private Instant recordedAt = Instant.now();
    private Instant voidedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "voided_by") private User voidedBy;
    private String voidReason;

    private String receiptKey;
    private String receiptName;

    protected Expenditure() { }

    public Expenditure(Activity activity, Budget budget, ExpenseCategory category, User recordedBy) {
        this.activity = activity; this.budget = budget; this.category = category; this.recordedBy = recordedBy;
    }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public Budget getBudget() { return budget; }
    public ExpenseCategory getCategory() { return category; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal v) { this.amount = v; }
    public LocalDate getSpentOn() { return spentOn; }
    public void setSpentOn(LocalDate v) { this.spentOn = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String v) { this.paymentReference = v; }
    public String getOverspendExplanation() { return overspendExplanation; }
    public void setOverspendExplanation(String v) { this.overspendExplanation = v; }
    public User getRecordedBy() { return recordedBy; }
    public Instant getRecordedAt() { return recordedAt; }
    public boolean isVoided() { return voidedAt != null; }
    public Instant getVoidedAt() { return voidedAt; }
    public User getVoidedBy() { return voidedBy; }
    public String getVoidReason() { return voidReason; }
    public String getReceiptKey() { return receiptKey; }
    public String getReceiptName() { return receiptName; }
    public void attachReceipt(String key, String name) { this.receiptKey = key; this.receiptName = name; }

    public void voidIt(User by, String reason) { this.voidedAt = Instant.now(); this.voidedBy = by; this.voidReason = reason; }
}
