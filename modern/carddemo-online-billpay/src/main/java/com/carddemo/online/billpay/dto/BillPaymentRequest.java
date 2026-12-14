package com.carddemo.online.billpay.dto;

/**
 * Request payload for Bill Payment ({@code COBIL00C} / {@code COBIL00.bms}).
 *
 * @param acctId  11-digit account ID ({@code ACTIDIN})
 * @param confirm confirmation flag: blank (lookup), {@code Y}/{@code y} (pay), or {@code N}/{@code n} (clear)
 */
public record BillPaymentRequest(String acctId, String confirm) {
}
