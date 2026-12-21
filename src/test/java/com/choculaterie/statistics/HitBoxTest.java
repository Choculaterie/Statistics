package com.choculaterie.statistics;

import org.junit.Test;
import static org.junit.Assert.*;

public class HitBoxTest {
    @Test public void itemHeaderOnlyRespondsInsideTheSprite() {
        assertTrue(HitBox.contains(172, 81, 18, 18, 172, 81));
        assertTrue(HitBox.contains(172, 81, 18, 18, 189.99, 98.99));
        assertFalse(HitBox.contains(172, 81, 18, 18, 190, 87));
        assertFalse(HitBox.contains(172, 81, 18, 18, 171.99, 87));
        assertFalse(HitBox.contains(172, 81, 18, 18, 181, 80));
        assertFalse(HitBox.contains(172, 81, 18, 18, 181, 99));
    }
}
