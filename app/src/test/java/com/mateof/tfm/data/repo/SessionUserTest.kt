package com.mateof.tfm.data.repo

import com.mateof.tfm.core.ApiException
import com.mateof.tfm.data.model.UserPermissionsDto
import com.mateof.tfm.data.model.WebAuthStatusDto
import com.mateof.tfm.data.model.WebAuthUserDto
import com.mateof.tfm.ui.screens.profiles.profileError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionUserTest {

    @Test
    fun aProfileIsAUserAndAnAppThatMustChooseSeesNothing() {
        val leo = SessionUser.of(
            WebAuthStatusDto(
                user = WebAuthUserDto(id = "p1", name = "Leo", isAdmin = false, isProfile = true,
                    permissions = UserPermissionsDto(sections = listOf("library"), maxAge = 7)),
                hasProfiles = true,
                profileId = "p1"
            )
        )
        assertFalse(leo.isAdmin)
        assertTrue(leo.library)
        assertFalse(leo.hasChannels)
        // Its profile was deleted: never the administrator.
        val nobody = SessionUser.of(WebAuthStatusDto(user = null, hasProfiles = true, profileId = null))
        assertFalse(nobody.isAdmin)
        assertFalse(nobody.library)
        assertFalse(nobody.hasChannels)
        // A server without users is still the administrator.
        assertTrue(SessionUser.of(WebAuthStatusDto(user = null)).isAdmin)
    }

    @Test
    fun aWrongPinIsSaidPlainly() {
        assertEquals("PIN incorrecto", profileError(ApiException("invalid_pin", "Wrong PIN", httpStatus = 401)))
        assertTrue(profileError(ApiException("too_many_attempts", "x", httpStatus = 429)).startsWith("Demasiados"))
    }
}
