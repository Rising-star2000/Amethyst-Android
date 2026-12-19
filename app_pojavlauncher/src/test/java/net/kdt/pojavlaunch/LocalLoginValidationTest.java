package net.kdt.pojavlaunch;

import net.kdt.pojavlaunch.fragments.LocalLoginFragment;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalLoginValidationTest {
    @Test
    public void testValidOfflineUsernames() {
        assertTrue(LocalLoginFragment.isValidOfflineUsername("Steve"));
        assertTrue(LocalLoginFragment.isValidOfflineUsername("abc"));
        assertTrue(LocalLoginFragment.isValidOfflineUsername("Player_123456789"));
        assertTrue(LocalLoginFragment.isValidOfflineUsername("  Alex_01  "));
    }

    @Test
    public void testInvalidOfflineUsernames() {
        assertFalse(LocalLoginFragment.isValidOfflineUsername(null));
        assertFalse(LocalLoginFragment.isValidOfflineUsername(""));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("   "));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("ab"));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("ThisUsernameIsWayTooLong"));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("Bad Name"));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("Player-1"));
        assertFalse(LocalLoginFragment.isValidOfflineUsername("user@mail.com"));
    }
}
