package com.carddemo.batch.readers.model;

import java.nio.file.Path;
import java.util.List;

public record AccountDumpResult(
        int recordsRead,
        List<String> displayLines,
        Path outFilePath,
        Path arryFilePath,
        Path vbrcFilePath,
        int vbrcRecordsWritten
) {
}
