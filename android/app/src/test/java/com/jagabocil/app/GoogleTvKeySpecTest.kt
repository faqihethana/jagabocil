package com.jagabocil.app

import android.security.keystore.KeyProperties
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GoogleTvKeySpecTest {
    @Test fun nonExportableRsaIdentityAllowsAndroidTlsToSignPrehashedHandshakeData() {
        val spec = GoogleTvIdentity.keySpec()
        assertTrue(KeyProperties.DIGEST_NONE in spec.digests)
        assertTrue(KeyProperties.ENCRYPTION_PADDING_NONE in spec.encryptionPaddings)
        assertTrue(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1 in spec.signaturePaddings)
        assertEquals(KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY, spec.purposes)
        assertNotEquals(GoogleTvIdentity.Legacy.keyAlias, spec.keystoreAlias)
    }
}
