package com.cfap.ministrytrack.settings;

/** Configurable, non-sensitive branding and display settings. Nothing here is hardcoded in the UI. */
public record BrandingResponse(String appName, String churchName, String churchAbbreviation,
                               String primaryColor, String accentColor, String currency) { }
