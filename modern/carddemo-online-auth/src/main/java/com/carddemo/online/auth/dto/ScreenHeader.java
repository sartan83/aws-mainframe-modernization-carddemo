package com.carddemo.online.auth.dto;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoConstants;

/**
 * Standard 3270 BMS screen header fields populated by {@code POPULATE-HEADER-INFO}
 * in {@code COSGN00C}, {@code COMEN01C}, and {@code COADM01C}.
 */
public record ScreenHeader(
        String title01,
        String title02,
        String tranId,
        String programName,
        String currentDate,
        String currentTime,
        String applId,
        String sysId) {

    public static final String DEFAULT_APPL_ID = "CARDDEMO";
    public static final String DEFAULT_SYS_ID = "CICS";

    public static ScreenHeader of(String tranId, String programName, CardDemoClock clock) {
        return new ScreenHeader(
                CardDemoConstants.TITLE_01_TRIMMED,
                CardDemoConstants.TITLE_02_TRIMMED,
                tranId,
                programName,
                clock.formattedDateMmDdYy(),
                clock.formattedTimeHhMmSs(),
                DEFAULT_APPL_ID,
                DEFAULT_SYS_ID
        );
    }
}
