package com.carddemo.batch.readers.model;

import java.nio.file.Path;
import java.util.List;

public record CardXrefDumpResult(
        int recordsRead,
        List<String> displayLines,
        Path outputFilePath
) {
}
