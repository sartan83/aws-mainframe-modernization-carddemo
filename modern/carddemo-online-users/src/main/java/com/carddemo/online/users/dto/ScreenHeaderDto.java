package com.carddemo.online.users.dto;

/**
 * Standard BMS screen header fields populated by {@code POPULATE-HEADER-INFO}.
 */
public record ScreenHeaderDto(
        String title01,
        String title02,
        String tranId,
        String pgmName,
        String curDate,
        String curTime) {
}
