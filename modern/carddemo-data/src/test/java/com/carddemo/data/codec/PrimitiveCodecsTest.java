package com.carddemo.data.codec;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrimitiveCodecsTest {

    @Test
    void ebcdicHighValuesAndLowValuesRoundTrip() {
        byte[] high = EbcdicCodec.highValuesBytes(8);
        assertTrue(EbcdicCodec.isHighValues(high));
        String decodedHigh = EbcdicCodec.decode(high);
        assertEquals("\u009F".repeat(8), decodedHigh);
        assertTrue(EbcdicCodec.isHighValues(decodedHigh));
        assertArrayEquals(high, EbcdicCodec.encode(decodedHigh));

        byte[] low = new byte[16];
        assertTrue(EbcdicCodec.isLowValues(low));
        assertTrue(EbcdicCodec.isLowValuesPlaceholder(low, 16));
        assertFalse(EbcdicCodec.isHighValues(low));

        byte[] fixed = EbcdicCodec.encodeFixed("ADMIN001", 10);
        assertEquals(10, fixed.length);
        assertEquals(EbcdicCodec.SPACE_BYTE, fixed[8]);
        assertEquals(EbcdicCodec.SPACE_BYTE, fixed[9]);
        assertEquals("ADMIN001", EbcdicCodec.decodeTrimRight(fixed, 0, 10));
    }

    @Test
    void zonedDecimalOverpunchPositiveAndNegative() {
        assertEquals(new BigDecimal("194.00"), ZonedDecimalCodec.decode("00000001940{", 2));
        assertEquals(new BigDecimal("-194.00"), ZonedDecimalCodec.decode("00000001940}", 2));

        char[] pos = {'{', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I'};
        char[] neg = {'}', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R'};
        for (int d = 0; d <= 9; d++) {
            BigDecimal expectedPos = new BigDecimal("1.0" + d);
            assertEquals(expectedPos, ZonedDecimalCodec.decode("0010" + pos[d], 2));
            assertEquals("0010" + pos[d], ZonedDecimalCodec.encode(expectedPos, 5, 2));

            BigDecimal expectedNeg = expectedPos.negate();
            assertEquals(expectedNeg, ZonedDecimalCodec.decode("0010" + neg[d], 2));
            assertEquals("0010" + neg[d], ZonedDecimalCodec.encode(expectedNeg, 5, 2));
        }

        // Plain ASCII digits and negative EBCDIC round-trip
        assertEquals(new BigDecimal("2020.00"), ZonedDecimalCodec.decode("000000202000", 2));
        byte[] ebcdicNeg = ZonedDecimalCodec.encodeEbcdic(new BigDecimal("-1234.56"), 11, 2);
        assertEquals(new BigDecimal("-1234.56"), ZonedDecimalCodec.decode(ebcdicNeg, 0, 11, 2));
        assertEquals(new BigDecimal("-1234.56"), ZonedDecimalCodec.decode(EbcdicCodec.decode(ebcdicNeg), 2));

        assertThrows(IllegalArgumentException.class, () -> ZonedDecimalCodec.decode("00001X", 2));
    }

    @Test
    void comp3PackedDecimalRoundTrip() {
        assertEquals(2, Comp3Codec.byteLength(3));
        assertEquals(3, Comp3Codec.byteLength(5));
        assertEquals(5, Comp3Codec.byteLength(9));
        assertEquals(6, Comp3Codec.byteLength(11));
        assertEquals(7, Comp3Codec.byteLength(12));

        byte[] pos = Comp3Codec.encode(new BigDecimal("123456.78"), 11, 2);
        assertEquals(6, pos.length);
        assertEquals(new BigDecimal("123456.78"), Comp3Codec.decode(pos, 0, 6, 2));

        byte[] neg = Comp3Codec.encode(new BigDecimal("-9876543210.12"), 12, 2);
        assertEquals(7, neg.length);
        assertEquals(new BigDecimal("-9876543210.12"), Comp3Codec.decode(neg, 0, 7, 2));

        byte[] unsigned = Comp3Codec.encodeUnsigned(747, 3);
        assertEquals(2, unsigned.length);
        assertEquals(747L, Comp3Codec.decodeLong(unsigned, 0, 2));

        // Alternative sign nibbles: 0xF (positive) and 0xB (negative)
        assertEquals(new BigDecimal("12.34"), Comp3Codec.decode(new byte[]{0x01, 0x23, 0x4F}, 0, 3, 2));
        assertEquals(new BigDecimal("-12.34"), Comp3Codec.decode(new byte[]{0x01, 0x23, 0x4B}, 0, 3, 2));

        assertThrows(IllegalArgumentException.class, () -> Comp3Codec.decode(new byte[]{0x01, 0x25}, 0, 2, 0));
    }

    @Test
    void binaryCompRoundTrip() {
        assertEquals(2, BinaryCompCodec.byteLength(4));
        assertEquals(4, BinaryCompCodec.byteLength(9));
        assertEquals(8, BinaryCompCodec.byteLength(11));

        byte[] b2 = BinaryCompCodec.encode(-42, 2);
        assertEquals(-42L, BinaryCompCodec.decodeSigned(b2, 0, 2));

        byte[] b4 = BinaryCompCodec.encode(123456789L, 4);
        assertEquals(123456789L, BinaryCompCodec.decodeUnsigned(b4, 0, 4));

        byte[] b8 = BinaryCompCodec.encodeBigDecimal(new BigDecimal("987654321.25"), 8, 2);
        assertEquals(new BigDecimal("987654321.25"), BinaryCompCodec.decodeBigDecimal(b8, 0, 8, 2));
    }
}
