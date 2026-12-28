package com.collector.inventory

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import com.collector.inventory.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManifestTest {
    @Test
    fun manifestHasNoInternetOrStoragePermissionsAndNoBackup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = context.packageManager
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions?.toList().orEmpty()
            .filter { it.startsWith("android.permission.") }
        assertTrue("Unexpected permissions: $permissions", permissions.isEmpty())
        val app = info.applicationInfo!!
        assertFalse(app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
        assertFalse(app.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0)
        assertNotNull(context.resources.getXml(R.xml.data_extraction_rules))
    }
}
