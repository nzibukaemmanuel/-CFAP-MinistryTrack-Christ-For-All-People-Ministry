package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.documents.FileStorage;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * One receipt per expenditure, attached by the coordinator who recorded it and never replaced (a wrong receipt means voiding the
 * expenditure). Visible only to people who may see the activity's finances, so the System Administrator never sees receipts.
 */
@Service
public class ReceiptService {
    private final ExpenditureRepository expenditures;
    private final FinanceAccess access;
    private final FileStorage storage;
    private final AuditService audit;

    public ReceiptService(ExpenditureRepository expenditures, FinanceAccess access, FileStorage storage, AuditService audit) {
        this.expenditures = expenditures; this.access = access; this.storage = storage; this.audit = audit;
    }

    public record Download(String fileName, String contentType, InputStream stream) { }

    private Expenditure viewable(UUID id) {
        Expenditure e = expenditures.findById(id).orElseThrow(() -> new NotFoundException("Expenditure not found"));
        if (!access.canView(e.getActivity())) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this financial information");
        return e;
    }

    @Transactional
    public void attach(UUID id, MultipartFile file) {
        Expenditure e = viewable(id);
        if (!access.isRecorder(e.getActivity())) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the coordinator assigned to the activity can attach receipts");
        if (e.isVoided()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ALREADY_VOIDED", "This expenditure is voided");
        if (e.getReceiptKey() != null) throw new ApiException(HttpStatus.CONFLICT, "RECEIPT_EXISTS", "A receipt is already attached");
        var stored = storage.store(file);
        e.attachReceipt(stored.key(), stored.fileName());
        audit.record("RECEIPT_ATTACHED", "EXPENDITURE", id, stored.fileName());
    }

    @Transactional
    public Download download(UUID id) {
        Expenditure e = viewable(id);
        if (e.getReceiptKey() == null) throw new NotFoundException("No receipt attached");
        try {
            audit.record("RECEIPT_VIEWED", "EXPENDITURE", id, e.getReceiptName());
            return new Download(e.getReceiptName(), FileStorage.contentTypeFor(e.getReceiptName()), storage.open(e.getReceiptKey()));
        } catch (java.io.IOException ex) {
            throw new NotFoundException("No receipt attached");
        }
    }
}
