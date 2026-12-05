package com.examfinder.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VisitorTest {

    @Test
    void 새_ID는_16진수_32자리이고_매번_다르다() {
        String a = Visitor.newId();
        String b = Visitor.newId();
        assertTrue(Visitor.isValid(a));
        assertNotEquals(a, b);
    }

    @Test
    void 형식이_다른_쿠키_값은_받지_않는다() {
        assertFalse(Visitor.isValid(null));
        assertFalse(Visitor.isValid(""));
        assertFalse(Visitor.isValid("ABCDEF0123456789ABCDEF0123456789"));
        assertFalse(Visitor.isValid("0123456789abcdef0123456789abcde"));
        assertFalse(Visitor.isValid("' OR 1=1 --0123456789abcdef01234"));
    }
}
