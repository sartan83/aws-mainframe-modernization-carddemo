package com.carddemo.batch.readers.model;

import java.nio.file.Path;
import java.util.List;

public record TranCatBalPrintResult(
        int recordsRead,
        Path backupFilePath,
        Path reportFilePath,
        List<String> reportLines
) {
}
