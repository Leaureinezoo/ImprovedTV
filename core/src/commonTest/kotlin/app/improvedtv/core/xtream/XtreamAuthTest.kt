package app.improvedtv.core.xtream

import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class XtreamAuthTest {
    @Test
    fun activeAccountWithStringNumbers() = runTest {
        val r = clientReturning(ACTIVE_STRINGS).authenticate() as AuthResult.Success
        assertEquals(
            AccountInfo(
                AccountStatus.ACTIVE, 1767225600, 2, 0,
                setOf(OutputFormat.M3U8, OutputFormat.TS, OutputFormat.RTMP),
            ),
            r.account,
        )
    }

    @Test
    fun activeAccountWithIntNumbersAndNullExpiry() = runTest {
        val r = clientReturning(ACTIVE_INTS_NULL_EXP).authenticate() as AuthResult.Success
        assertNull(r.account.expiresAtEpochSeconds)
    }

    @Test
    fun authZeroIsInvalidCredentials() = runTest {
        assertEquals(AuthResult.InvalidCredentials, clientReturning(AUTH_ZERO).authenticate())
    }

    @Test
    fun emptyArrayIsInvalidCredentials() = runTest {
        assertEquals(AuthResult.InvalidCredentials, clientReturning("[]").authenticate())
    }

    @Test
    fun expiredAccount() = runTest {
        assertEquals(AuthResult.AccountUnavailable(AccountStatus.EXPIRED), clientReturning(EXPIRED).authenticate())
    }

    @Test
    fun htmlIsUnexpected() = runTest {
        assertIs<AuthResult.UnexpectedResponse>(clientReturning("<html>…</html>").authenticate())
    }

    @Test
    fun networkErrorIsUnreachableAndRedacted() = runTest {
        val r = clientThrowing(IOException("failed http://d/player_api.php?username=moi&password=secret")).authenticate()
        val u = assertIs<AuthResult.Unreachable>(r)
        assertFalse("secret" in u.reason)
        assertFalse("moi" in u.reason)
    }
}
