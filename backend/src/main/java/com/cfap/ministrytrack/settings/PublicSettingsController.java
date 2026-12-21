package com.cfap.ministrytrack.settings;

import com.cfap.ministrytrack.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public")
@Tag(name = "Public")
public class PublicSettingsController {

    private final SettingsService settingsService;

    public PublicSettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping("/branding")
    @Operation(summary = "Public branding and display configuration (no authentication required)")
    public ApiResponse<BrandingResponse> branding() {
        return ApiResponse.ok(settingsService.branding());
    }
}
