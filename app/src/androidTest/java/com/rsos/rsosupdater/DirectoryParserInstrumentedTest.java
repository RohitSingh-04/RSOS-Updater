package com.rsos.rsosupdater;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.rsos.rsosupdater.data.DirectoryParser;
import com.rsos.rsosupdater.model.DirectoryApp;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

@RunWith(AndroidJUnit4.class)
public class DirectoryParserInstrumentedTest {

    @Test
    public void parse_requiresPackageName_andReadsMetadata() throws JSONException {
        String json = "["
                + "{\"app_name\":\"MissingPkg\",\"latest_version\":\"1.0\",\"url\":\"https://example.com/a.apk\"},"
                + "{\"app_name\":\"RSOS Updater\",\"package_name\":\"com.rsos.rsosupdater\",\"latest_version\":\"1.0.1\",\"latest_version_code\":2,\"category\":\"General\",\"is_system\":false,\"release_date\":\"02/12/2026\",\"url\":\"https://example.com/updater.apk\",\"icon_url\":\"https://example.com/icon.png\"}"
                + "]";

        List<DirectoryApp> apps = DirectoryParser.parse(json);
        assertEquals(1, apps.size());

        DirectoryApp app = apps.get(0);
        assertEquals("com.rsos.rsosupdater", app.packageName);
        assertEquals("com.rsos.rsosupdater", app.entryKey);
        assertEquals("RSOS Updater", app.appName);
        assertEquals("1.0.1", app.latestVersionName);
        assertEquals(2L, app.latestVersionCode);
        assertEquals("General", app.category);
        assertNotNull(app.declaredSystemApp);
        assertFalse(app.declaredSystemApp);
        assertEquals("https://example.com/icon.png", app.iconUrl);
    }
}
