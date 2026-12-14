package com.carddemo.batch.readers.model;

/**
 * Input/output data source mode for CardDemo batch reader and utility jobs.
 */
public enum DataSourceMode {
    POSTGRES,
    ASCII_FILE,
    EBCDIC_FILE;

    public static DataSourceMode fromParameter(String value) {
        if (value == null || value.isBlank()) {
            return POSTGRES;
        }
        return DataSourceMode.valueOf(value.trim().toUpperCase());
    }
}
