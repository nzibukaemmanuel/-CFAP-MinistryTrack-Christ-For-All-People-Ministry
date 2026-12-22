package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.finance.FinanceDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Finance")
public class FinanceController {
    private final FinanceService service;
    private final ReceiptService receipts;

    public FinanceController(FinanceService service, ReceiptService receipts) { this.service = service; this.receipts = receipts; }

    @GetMapping("/expense-categories")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<List<CategoryDto>> categories() { return ApiResponse.ok(service.categories()); }

    /** Approval queue / budget list for those who decide budgets. */
    @GetMapping("/budgets")
    @PreAuthorize("hasAuthority('BUDGET_APPROVE')")
    public ApiResponse<PageResponse<BudgetDto>> queue(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.queue(status, pageable), b -> b));
    }

    @GetMapping("/activities/{id}/finance")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<ActivityFinance> activityFinance(@PathVariable UUID id) { return ApiResponse.ok(service.activityFinance(id)); }

    @GetMapping("/ministries/{id}/finance")
    @PreAuthorize("hasAuthority('FINANCE_VIEW')")
    public ApiResponse<MinistryFinance> ministryFinance(@PathVariable UUID id) { return ApiResponse.ok(service.ministryFinance(id)); }

    @PostMapping("/activities/{id}/budgets")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BUDGET_REQUEST')")
    public ApiResponse<BudgetDto> createBudget(@PathVariable UUID id, @Valid @RequestBody BudgetForm body) { return ApiResponse.ok(service.createBudget(id, body)); }

    @PutMapping("/budgets/{id}")
    @PreAuthorize("hasAuthority('BUDGET_REQUEST')")
    public ApiResponse<BudgetDto> updateBudget(@PathVariable UUID id, @Valid @RequestBody BudgetForm body) { return ApiResponse.ok(service.updateBudget(id, body)); }

    @PostMapping("/budgets/{id}/submit")
    @PreAuthorize("hasAuthority('BUDGET_REQUEST')")
    public ApiResponse<BudgetDto> submit(@PathVariable UUID id) { return ApiResponse.ok(service.submit(id)); }

    @PostMapping("/budgets/{id}/decision")
    @PreAuthorize("hasAuthority('BUDGET_APPROVE')")
    public ApiResponse<BudgetDto> decide(@PathVariable UUID id, @Valid @RequestBody BudgetDecision body) { return ApiResponse.ok(service.decide(id, body)); }

    @PostMapping("/activities/{id}/expenditures")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EXPENDITURE_RECORD')")
    public ApiResponse<ExpenditureDto> record(@PathVariable UUID id, @Valid @RequestBody ExpenditureForm body) { return ApiResponse.ok(service.record(id, body)); }

    @PostMapping("/expenditures/{id}/void")
    @PreAuthorize("hasAnyAuthority('EXPENDITURE_RECORD','BUDGET_APPROVE')")
    public ApiResponse<ExpenditureDto> voidExpenditure(@PathVariable UUID id, @Valid @RequestBody VoidRequest body) { return ApiResponse.ok(service.voidExpenditure(id, body)); }

    @PostMapping(value = "/expenditures/{id}/receipt", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('EXPENDITURE_RECORD')")
    public ApiResponse<Void> attachReceipt(@PathVariable UUID id, @RequestPart("file") org.springframework.web.multipart.MultipartFile file) {
        receipts.attach(id, file);
        return ApiResponse.ok(null);
    }

    @GetMapping("/expenditures/{id}/receipt")
    @PreAuthorize("hasAuthority('FINANCE_VIEW') or hasAuthority('EXPENDITURE_RECORD')")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.InputStreamResource> receipt(@PathVariable UUID id) {
        var d = receipts.download(id);
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(d.contentType()))
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, org.springframework.http.ContentDisposition.attachment().filename(d.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").header(org.springframework.http.HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(new org.springframework.core.io.InputStreamResource(d.stream()));
    }
}
