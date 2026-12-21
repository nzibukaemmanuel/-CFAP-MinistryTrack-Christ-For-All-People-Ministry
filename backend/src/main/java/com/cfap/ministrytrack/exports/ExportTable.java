package com.cfap.ministrytrack.exports;

import java.util.List;

/** A titled table of text cells: the single shape every export format is rendered from. */
public record ExportTable(String title, List<String> headers, List<List<String>> rows) { }
