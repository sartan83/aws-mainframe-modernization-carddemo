package com.carddemo.batch.migration;

/**
 * One record written to the CBIMPORT error file.
 *
 * @param recordNumber 1-based position of the 500-byte record in the export file
 */
public record ImportRejection(long recordNumber, String recordType, long sequenceNum, String message) {
}
