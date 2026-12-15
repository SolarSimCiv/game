import net.notaglitch.SolarSim.NagIdentity;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.Assert.*;

public class NagIdentityTest {
    @Test public void matchesPreviouslyPersistedVsPlayerToken() {
        String account = "a26f7c19-8451-4de5-8848-22ca6e634e51";
        String existing = UUID.nameUUIDFromBytes(("nag:" + account)
            .getBytes(StandardCharsets.UTF_8)).toString();
        assertEquals(existing, NagIdentity.token(account));
    }

    @Test public void reusingAccountOnAnotherClientKeepsSameCivilization() {
        String account = "a26f7c19-8451-4de5-8848-22ca6e634e51";
        String windowsLogin = NagIdentity.token(account);
        String androidLogin = NagIdentity.token(account);
        String websiteMapLogin = NagIdentity.token(account);
        assertEquals(windowsLogin, androidLogin);
        assertEquals(androidLogin, websiteMapLogin);
        assertNotEquals(windowsLogin,
                NagIdentity.token("b36f7c19-8451-4de5-8848-22ca6e634e51"));
    }

    @Test public void invalidAccountCannotAcquireAnIdentity() {
        for (String id : new String[]{null, "", "   "}) {
            try {
                NagIdentity.token(id);
                fail("Unverified account must not be given a player identity");
            } catch (IllegalArgumentException expected) {}
        }
    }
}
