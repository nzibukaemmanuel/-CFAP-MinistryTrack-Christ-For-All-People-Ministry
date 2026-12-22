package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAccess;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.finance.FinanceDtos.*;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryDtos.PersonRef;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import com.cfap.ministrytrack.settings.SystemSetting;
import com.cfap.ministrytrack.settings.SystemSettingRepository;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Budget requests and recorded spending for activities.
 * Budget: DRAFT -> SUBMITTED -> APPROVED | REJECTED. A decided budget is never edited; a rejected request is followed by a new one.
 * Spending is only recorded against an approved budget; going over it needs a written explanation. Nothing is deleted:
 * a mistaken expenditure is voided with a reason and excluded from totals. All money is BigDecimal.
 */
@Service
public class FinanceService {
    private static final Set<Budget.Status> OPEN = EnumSet.of(Budget.Status.DRAFT, Budget.Status.SUBMITTED, Budget.Status.APPROVED);
    private static final Set<Activity.Status> SPENDABLE = EnumSet.of(Activity.Status.APPROVED, Activity.Status.IN_PROGRESS,
            Activity.Status.DELAYED, Activity.Status.COMPLETED);

    private final BudgetRepository budgets;
    private final ExpenditureRepository expenditures;
    private final ExpenseCategoryRepository categories;
    private final ActivityRepository activities;
    private final MinistryRepository ministries;
    private final UserRepository users;
    private final SystemSettingRepository settings;
    private final ActivityAccess activityAccess;
    private final FinanceAccess access;
    private final AuditService audit;
    private final com.cfap.ministrytrack.notifications.Notifier notifier;

    public FinanceService(BudgetRepository budgets, ExpenditureRepository expenditures, ExpenseCategoryRepository categories,
                          ActivityRepository activities, MinistryRepository ministries, UserRepository users, SystemSettingRepository settings,
                          ActivityAccess activityAccess, FinanceAccess access, AuditService audit, com.cfap.ministrytrack.notifications.Notifier notifier) {
        this.notifier = notifier;
        this.budgets = budgets; this.expenditures = expenditures; this.categories = categories; this.activities = activities;
        this.ministries = ministries; this.users = users; this.settings = settings; this.activityAccess = activityAccess;
        this.access = access; this.audit = audit;
    }

    // ---- queries -------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<CategoryDto> categories() {
        return categories.findAllByOrderByNameAsc().stream().map(c -> new CategoryDto(c.getId(), c.getName(), c.isActive())).toList();
    }

    @Transactional(readOnly = true)
    public Page<BudgetDto> queue(String status, Pageable pageable) {
        Budget.Status s = null;
        if (status != null && !status.isBlank()) {
            try { s = Budget.Status.valueOf(status.trim().toUpperCase()); }
            catch (IllegalArgumentException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Unknown budget status"); }
        }
        return budgets.queue(s, pageable).map(this::dto);
    }

    @Transactional(readOnly = true)
    public ActivityFinance activityFinance(UUID activityId) {
        Activity a = viewable(activityId);
        List<Budget> all = budgets.findByActivityIdOrderByCreatedAtDesc(a.getId());
        Budget active = all.stream().filter(b -> b.getStatus() == Budget.Status.APPROVED).findFirst().orElse(null);
        BigDecimal approved = active == null ? BigDecimal.ZERO : active.getApprovedAmount();
        BigDecimal spent = active == null ? BigDecimal.ZERO : expenditures.totalSpent(active.getId());
        List<ExpenditureDto> rows = expenditures.findForActivity(a.getId()).stream().map(this::dto).toList();
        return new ActivityFinance(currency(), a.getId(), a.getTitle(), a.getEstimatedBudget(), all.stream().map(this::dto).toList(),
                approved, spent, approved.subtract(spent), spent.compareTo(approved) > 0, rows,
                access.canRequest(a) && activityOpen(a) && !budgets.existsByActivityIdAndStatusIn(a.getId(), OPEN),
                access.isRecorder(a) && active != null && SPENDABLE.contains(a.getStatus()));
    }

    @Transactional(readOnly = true)
    public MinistryFinance ministryFinance(UUID ministryId) {
        Ministry m = ministries.findById(ministryId).orElseThrow(() -> new NotFoundException("Department not found"));
        if (!access.canViewMinistry(m)) throw denied();
        Map<UUID, BigDecimal> spentBy = new HashMap<>();
        for (Object[] r : expenditures.spentByActivity(ministryId)) spentBy.put((UUID) r[0], (BigDecimal) r[1]);
        BigDecimal approved = BigDecimal.ZERO, spent = BigDecimal.ZERO;
        List<Row> rows = new java.util.ArrayList<>();
        for (Budget b : budgets.approvedForMinistry(ministryId)) {
            BigDecimal sp = spentBy.getOrDefault(b.getActivity().getId(), BigDecimal.ZERO);
            approved = approved.add(b.getApprovedAmount()); spent = spent.add(sp);
            rows.add(new Row(b.getActivity().getId(), b.getActivity().getTitle(), b.getActivity().getStatus().name(), b.getApprovedAmount(), sp,
                    b.getApprovedAmount().subtract(sp), sp.compareTo(b.getApprovedAmount()) > 0));
        }
        return new MinistryFinance(currency(), m.getId(), m.getName(), approved, spent, approved.subtract(spent), rows);
    }

    // ---- budget requests -----------------------------------------------------------------------------------------

    @Transactional
    public BudgetDto createBudget(UUID activityId, BudgetForm f) {
        Activity a = requestable(activityId);
        if (budgets.existsByActivityIdAndStatusIn(a.getId(), OPEN)) {
            throw new ApiException(HttpStatus.CONFLICT, "BUDGET_EXISTS", "This activity already has an open or approved budget");
        }
        Budget b = new Budget(a, currentUser());
        b.setRequestedAmount(f.requestedAmount()); b.setJustification(f.justification().trim());
        budgets.save(b);
        audit.record("BUDGET_CREATED", "BUDGET", b.getId(), a.getTitle() + ": " + b.getRequestedAmount());
        return dto(b);
    }

    @Transactional
    public BudgetDto updateBudget(UUID id, BudgetForm f) {
        Budget b = budget(id);
        requestable(b.getActivity().getId());
        if (b.getStatus() != Budget.Status.DRAFT) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BUDGET_LOCKED", "Only a draft budget can be edited");
        b.setRequestedAmount(f.requestedAmount()); b.setJustification(f.justification().trim());
        audit.record("BUDGET_UPDATED", "BUDGET", b.getId(), b.getActivity().getTitle() + ": " + b.getRequestedAmount());
        return dto(b);
    }

    @Transactional
    public BudgetDto submit(UUID id) {
        Budget b = budget(id);
        requestable(b.getActivity().getId());
        if (b.getStatus() != Budget.Status.DRAFT) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BUDGET_LOCKED", "Only a draft budget can be submitted");
        b.setStatus(Budget.Status.SUBMITTED);
        audit.record("BUDGET_SUBMITTED", "BUDGET", b.getId(), b.getActivity().getTitle() + ": " + b.getRequestedAmount());
        notifier.toPermission("BUDGET_APPROVE", SecurityUtils.currentUserId().orElse(null), "BUDGET_SUBMITTED", "Budget awaiting a decision",
                b.getActivity().getTitle() + ": " + b.getRequestedAmount() + " requested.", "BUDGET", b.getId());
        return dto(b);
    }

    @Transactional
    public BudgetDto decide(UUID id, BudgetDecision d) {
        Budget b = budget(id);
        if (!access.canDecide()) throw denied();
        if (b.getRequestedBy().getId().equals(SecurityUtils.currentUserId().orElse(null))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "SELF_APPROVAL", "You cannot decide a budget you requested");
        }
        if (b.getStatus() != Budget.Status.SUBMITTED) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NOT_SUBMITTED", "Only a submitted budget can be decided");
        String comments = d.comments() == null || d.comments().isBlank() ? null : d.comments().trim();
        if (d.outcome() == BudgetDecision.Outcome.REJECT) {
            if (comments == null) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMENTS_REQUIRED", "Explain why the budget is rejected");
            b.decide(Budget.Status.REJECTED, null, comments, currentUser());
            audit.record("BUDGET_REJECTED", "BUDGET", b.getId(), b.getActivity().getTitle() + ": " + comments);
        } else {
            BigDecimal amount = d.approvedAmount() == null ? b.getRequestedAmount() : d.approvedAmount();
            b.decide(Budget.Status.APPROVED, amount, comments, currentUser());
            audit.record("BUDGET_APPROVED", "BUDGET", b.getId(), b.getActivity().getTitle() + ": " + amount);
        }
        notifier.toUser(b.getRequestedBy().getId(), SecurityUtils.currentUserId().orElse(null), "BUDGET_DECIDED",
                b.getStatus() == Budget.Status.APPROVED ? "Budget approved" : "Budget rejected", b.getActivity().getTitle() + (comments == null ? "" : ": " + comments), "BUDGET", b.getId());
        return dto(b);
    }

    // ---- expenditure ---------------------------------------------------------------------------------------------

    @Transactional
    public ExpenditureDto record(UUID activityId, ExpenditureForm f) {
        Activity a = viewable(activityId);
        if (!access.isRecorder(a)) throw denied();
        if (!SPENDABLE.contains(a.getStatus())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_NOT_SPENDABLE", "Spending can only be recorded for an approved, running or completed activity");
        }
        Budget b = budgets.findFirstByActivityIdAndStatus(a.getId(), Budget.Status.APPROVED)
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "NO_APPROVED_BUDGET", "This activity has no approved budget"));
        ExpenseCategory c = categories.findById(f.categoryId()).orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_CATEGORY", "Unknown expense category"));
        if (!c.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_CATEGORY", "This expense category is inactive");
        String explanation = f.overspendExplanation() == null || f.overspendExplanation().isBlank() ? null : f.overspendExplanation().trim();
        boolean over = expenditures.totalSpent(b.getId()).add(f.amount()).compareTo(b.getApprovedAmount()) > 0;
        if (over && explanation == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OVERSPEND_EXPLANATION_REQUIRED", "This spending exceeds the approved budget; explain the overspend");
        }
        Expenditure e = new Expenditure(a, b, c, currentUser());
        e.setAmount(f.amount()); e.setSpentOn(f.spentOn()); e.setDescription(f.description().trim());
        e.setPaymentReference(f.paymentReference() == null || f.paymentReference().isBlank() ? null : f.paymentReference().trim());
        e.setOverspendExplanation(over ? explanation : null);
        expenditures.save(e);
        audit.record(over ? "EXPENDITURE_RECORDED_OVERSPEND" : "EXPENDITURE_RECORDED", "EXPENDITURE", e.getId(), a.getTitle() + ": " + f.amount());
        return dto(e);
    }

    @Transactional
    public ExpenditureDto voidExpenditure(UUID id, VoidRequest r) {
        Expenditure e = expenditures.findById(id).orElseThrow(() -> new NotFoundException("Expenditure not found"));
        Activity a = viewable(e.getActivity().getId());
        boolean own = e.getRecordedBy().getId().equals(SecurityUtils.currentUserId().orElse(null));
        if (!(own && access.isRecorder(a)) && !(access.canDecide() && access.canView(a))) throw denied();
        if (e.isVoided()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ALREADY_VOIDED", "This expenditure is already voided");
        e.voidIt(currentUser(), r.reason().trim());
        audit.record("EXPENDITURE_VOIDED", "EXPENDITURE", e.getId(), a.getTitle() + ": " + e.getAmount() + " - " + e.getVoidReason());
        return dto(e);
    }

    // ---- helpers -------------------------------------------------------------------------------------------------

    private static ApiException denied() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this financial information"); }

    private static boolean activityOpen(Activity a) {
        return a.getStatus() != Activity.Status.CANCELLED && a.getStatus() != Activity.Status.COMPLETED;
    }

    /** Activity the caller may see at all (404 otherwise) and whose finances they may see (403 otherwise). */
    private Activity viewable(UUID id) {
        Activity a = activities.findById(id).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        if (!access.canView(a)) throw denied();
        return a;
    }

    private Activity requestable(UUID id) {
        Activity a = activities.findById(id).orElseThrow(() -> new NotFoundException("Activity not found"));
        if (!activityAccess.canView(a)) throw new NotFoundException("Activity not found");
        if (!access.canRequest(a)) throw denied();
        if (!activityOpen(a)) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTIVITY_CLOSED", "This activity is completed or cancelled");
        return a;
    }

    private Budget budget(UUID id) {
        Budget b = budgets.findById(id).orElseThrow(() -> new NotFoundException("Budget not found"));
        Activity a = b.getActivity();
        if (!activityAccess.canView(a) || !(access.canView(a) || access.canDecide())) throw new NotFoundException("Budget not found");
        return b;
    }

    private String currency() { return settings.findById("finance.currency").map(SystemSetting::getValue).orElse("RWF"); }

    private User currentUser() {
        return users.findById(SecurityUtils.currentUserId().orElseThrow()).orElseThrow();
    }

    private static PersonRef person(User u) { return u == null ? null : new PersonRef(u.getId(), u.getFirstName() + " " + u.getLastName()); }

    private BudgetDto dto(Budget b) {
        Activity a = b.getActivity();
        boolean requester = access.canRequest(a) && activityOpen(a);
        boolean draft = b.getStatus() == Budget.Status.DRAFT;
        boolean decide = b.getStatus() == Budget.Status.SUBMITTED && access.canDecide()
                && !b.getRequestedBy().getId().equals(SecurityUtils.currentUserId().orElse(null));
        return new BudgetDto(b.getId(), a.getId(), a.getTitle(), a.getMinistry().getId(), a.getMinistry().getName(), b.getRequestedAmount(),
                b.getApprovedAmount(), b.getStatus().name(), b.getJustification(), b.getDecisionComments(), person(b.getRequestedBy()),
                person(b.getDecidedBy()), b.getDecidedAt(), b.getCreatedAt(), new Capabilities(requester && draft, requester && draft, decide));
    }

    private ExpenditureDto dto(Expenditure e) {
        boolean own = e.getRecordedBy().getId().equals(SecurityUtils.currentUserId().orElse(null));
        boolean canVoid = !e.isVoided() && ((own && access.isRecorder(e.getActivity())) || (access.canDecide() && access.canView(e.getActivity())));
        return new ExpenditureDto(e.getId(), e.getBudget().getId(), e.getCategory().getId(), e.getCategory().getName(), e.getAmount(), e.getSpentOn(),
                e.getDescription(), e.getPaymentReference(), e.getOverspendExplanation(), person(e.getRecordedBy()), e.getRecordedAt(),
                e.isVoided(), e.getVoidedAt(), person(e.getVoidedBy()), e.getVoidReason(), canVoid,
                e.getReceiptName(), !e.isVoided() && e.getReceiptKey() == null && own && access.isRecorder(e.getActivity()));
    }
}
