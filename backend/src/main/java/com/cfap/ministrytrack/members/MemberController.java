package com.cfap.ministrytrack.members;

import com.cfap.ministrytrack.common.api.ApiResponse;
import com.cfap.ministrytrack.common.api.PageResponse;
import com.cfap.ministrytrack.members.MemberDtos.*;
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
@RequestMapping("/api/v1/ministries/{ministryId}")
@Tag(name = "Department members")
@PreAuthorize("isAuthenticated()")
public class MemberController {
    private final MemberService service;

    public MemberController(MemberService service) { this.service = service; }

    @GetMapping("/members")
    public ApiResponse<PageResponse<MemberDto>> list(@PathVariable UUID ministryId,
                                                     @RequestParam(defaultValue = "false") boolean includeFormer,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "50") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("user.lastName", "user.firstName").and(Sort.by("id")));
        return ApiResponse.ok(PageResponse.of(service.list(ministryId, includeFormer, pageable), m -> m));
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MemberDto> add(@PathVariable UUID ministryId, @Valid @RequestBody AddMember body) {
        return ApiResponse.ok(service.add(ministryId, body));
    }

    @PatchMapping("/members/{userId}")
    public ApiResponse<MemberDto> changeRole(@PathVariable UUID ministryId, @PathVariable UUID userId, @Valid @RequestBody ChangeRole body) {
        return ApiResponse.ok(service.changeRole(ministryId, userId, body.memberRole()));
    }

    @DeleteMapping("/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID ministryId, @PathVariable UUID userId) { service.remove(ministryId, userId); }

    @GetMapping("/member-candidates")
    public ApiResponse<List<Candidate>> candidates(@PathVariable UUID ministryId, @RequestParam(required = false) String q) {
        return ApiResponse.ok(service.candidates(ministryId, q));
    }
}
