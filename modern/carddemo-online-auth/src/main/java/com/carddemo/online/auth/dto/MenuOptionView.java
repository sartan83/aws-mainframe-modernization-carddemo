package com.carddemo.online.auth.dto;

import com.carddemo.common.CardDemoConstants;

/**
 * Display model for a single menu option on {@code COMEN01} or {@code COADM01},
 * mirroring {@code BUILD-MENU-OPTIONS} ({@code 01. Account View}, etc.).
 */
public record MenuOptionView(
        int number,
        String formattedNumber,
        String name,
        String displayText,
        String programName,
        String tranId,
        String userType,
        String targetUrl) {

    public static MenuOptionView from(CardDemoConstants.MenuOption option, String tranId, String targetUrl) {
        String formattedNum = String.format("%02d", option.number());
        return new MenuOptionView(
                option.number(),
                formattedNum,
                option.name(),
                formattedNum + ". " + option.name(),
                option.programName(),
                tranId,
                option.userType(),
                targetUrl
        );
    }
}
