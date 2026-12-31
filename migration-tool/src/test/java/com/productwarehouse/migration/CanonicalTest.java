package com.productwarehouse.migration;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CanonicalTest {
    @Test
    void canonicalJsonSortsKeysAndNormalizesNumbersWithoutChangingSemantics() {
        String raw = "{\"b\":1.50,\"a\":[true,false,null],\"c\":{\"z\":\"中文\",\"y\":-0.0},\"d\":1e3}";
        assertEquals("{\"a\":[true,false,null],\"b\":1.5,\"c\":{\"y\":0,\"z\":\"中文\"},\"d\":1000}",
                Canonical.canonicalJson(raw));
    }

    @Test
    void canonicalJsonKeepsStringContentDistinctFromNumbersAndBooleans() {
        assertEquals("[\"1\",1,\"true\",true,\"null\",null]",
                Canonical.canonicalJson("[\"1\", 1, \"true\", true, \"null\", null]"));
        assertNotEquals(Canonical.canonicalJson("{\"a\":\"1\"}"), Canonical.canonicalJson("{\"a\":1}"));
    }

    @Test
    void canonicalJsonRejectsMalformedInput() {
        assertThrows(MigrationException.class, () -> Canonical.canonicalJson("{\"a\":"));
    }

    @Test
    void canonicalDecimalStripsNoiseButKeepsExactValue() {
        assertEquals("123.45", Canonical.canonicalDecimal(new BigDecimal("000123.4500")));
        assertEquals("0", Canonical.canonicalDecimal(new BigDecimal("-0.00")));
        assertEquals("1000", Canonical.canonicalDecimal(new BigDecimal("1E+3")));
        assertEquals("9876543210.99", Canonical.canonicalDecimal(new BigDecimal("9876543210.99")));
        assertEquals("0.000001", Canonical.canonicalDecimal(new BigDecimal("0.0000010")));
    }

    @Test
    void rowDigestIsDeterministicAndFieldBoundarySensitive() {
        Canonical.RowDigest a = new Canonical.RowDigest();
        a.field("S", "ab");
        a.field("S", "c");
        a.endRow();
        Canonical.RowDigest b = new Canonical.RowDigest();
        b.field("S", "ab");
        b.field("S", "c");
        b.endRow();
        Canonical.RowDigest c = new Canonical.RowDigest();
        c.field("S", "a");
        c.field("S", "bc");
        c.endRow();
        assertEquals(a.finish(), b.finish());
        assertNotEquals(a.finish(), c.finish());
        assertEquals(64, a.finish().length());
    }

    @Test
    void rowDigestDistinguishesNullFromEmptyString() {
        Canonical.RowDigest a = new Canonical.RowDigest();
        a.nullField();
        a.endRow();
        Canonical.RowDigest b = new Canonical.RowDigest();
        b.field("S", "");
        b.endRow();
        assertNotEquals(a.finish(), b.finish());
    }
}
