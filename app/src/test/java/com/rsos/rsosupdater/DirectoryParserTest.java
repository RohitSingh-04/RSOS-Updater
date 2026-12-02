package com.rsos.rsosupdater;

import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.DirectoryApp;
import com.rsos.rsosupdater.model.InstalledAppInfo;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DirectoryParserTest {

    @Test
    public void appStateItem_androidFlagsWinOverJson_andRestrictedNeverGuesses() {
        DirectoryApp appDeclaredUser = new DirectoryApp(
                "com.rsos.sample",
                "Sample",
                "1.0.1",
                2L,
                "02/12/2026",
                "https://example.com/app.apk",
                "Desc",
                "https://example.com/icon.png",
                "General",
                Boolean.FALSE,
                -1L,
                null
        );

        // Installed as updated system app -> Android wins over JSON is_system=false
        InstalledAppInfo updatedSystem = new InstalledAppInfo(
                true, false, "com.rsos.sample", "1.0.0", 1L, true, true, "Sample", 0
        );
        AppStateItem installedItem = new AppStateItem(
                appDeclaredUser, "com.rsos.sample", updatedSystem, AppInstallStatus.UPDATE_AVAILABLE, null, true
        );
        assertTrue(installedItem.isSystemApp());
        assertEquals("System App (Updated)", installedItem.getAppTypeLabel());

        // Uninstalled -> JSON is_system fallback
        AppStateItem uninstalledItem = new AppStateItem(
                appDeclaredUser, "com.rsos.sample", InstalledAppInfo.notInstalled("com.rsos.sample"),
                AppInstallStatus.NOT_INSTALLED, null, false
        );
        assertFalse(uninstalledItem.isSystemApp());
        assertEquals("User App", uninstalledItem.getAppTypeLabel());

        // Visibility restricted -> Unknown (Restricted), never guesses
        AppStateItem restrictedItem = new AppStateItem(
                appDeclaredUser, "com.rsos.sample", InstalledAppInfo.restricted("com.rsos.sample"),
                AppInstallStatus.VISIBILITY_RESTRICTED, null, false
        );
        assertFalse(restrictedItem.isSystemApp());
        assertEquals("Unknown (Restricted)", restrictedItem.getAppTypeLabel());
    }
}
