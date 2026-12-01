package com.rsos.rsosupdater;

import com.rsos.rsosupdater.pm.PackageStateHelper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VersionCompareTest {

    @Test
    public void equalVersions_returnZero() {
        assertEquals(0, PackageStateHelper.compareVersionStrings("1.0.0", "1.0.0"));
        assertEquals(0, PackageStateHelper.compareVersionStrings("v1.6.2", "1.6.2"));
        assertEquals(0, PackageStateHelper.compareVersionStrings("1.0.0+1", "1.0.0"));
    }

    @Test
    public void olderInstalled_returnsNegative() {
        assertTrue(PackageStateHelper.compareVersionStrings("1.0.0", "1.6.2") < 0);
        assertTrue(PackageStateHelper.compareVersionStrings("1.2.9", "1.10.0") < 0);
        assertTrue(PackageStateHelper.compareVersionStrings("1.0", "1.0.1") < 0);
    }

    @Test
    public void newerInstalled_returnsPositive() {
        assertTrue(PackageStateHelper.compareVersionStrings("2.0.0", "1.6.2") > 0);
        assertTrue(PackageStateHelper.compareVersionStrings("1.10.0", "1.2.9") > 0);
    }
}
