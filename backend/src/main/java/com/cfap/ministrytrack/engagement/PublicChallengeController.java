package com.cfap.ministrytrack.engagement;

import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/challenge")
@Tag(name = "Members portal (public)")
public class PublicChallengeController {
    private final PublicGuard guard;

    public PublicChallengeController(PublicGuard guard) { this.guard = guard; }

    @GetMapping
    public ApiResponse<PublicGuard.Challenge> challenge() { return ApiResponse.ok(guard.issue()); }
}
