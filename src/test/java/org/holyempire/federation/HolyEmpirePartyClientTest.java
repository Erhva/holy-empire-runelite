package org.holyempire.federation;
import com.google.gson.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class HolyEmpirePartyClientTest {
 @Test public void validatesPartyAndDirectMessage() throws Exception {
    JsonObject o=new JsonParser().parse("{\"party\":{\"code\":\"12345\",\"members\":[{\"id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"name\":\"Alice\",\"mine\":true,\"leader\":true}]},\"invites\":[],\"messages\":[{\"id\":1,\"contact\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"name\":\"Bob\",\"mine\":false,\"text\":\"Hello\"}]}").getAsJsonObject();
    HolyEmpirePartyClient.Snapshot s=HolyEmpirePartyClient.parse(o);
    assertTrue(s.inParty());assertTrue(s.leader());assertEquals(1,s.members.size());
    assertEquals("Hello",s.messages.get(0).text);
    o.getAsJsonArray("messages").get(0).getAsJsonObject().addProperty("contact","invalid");
    try{HolyEmpirePartyClient.parse(o);fail("Invalid contact accepted");}catch(java.io.IOException expected){}
 }

	@Test
	public void parsesJoinRequestRequirementWarningAndPerAccountConsent() throws Exception
	{
		String json = "{"
			+ "\"party\":{\"id\":\"0123456789abcdef0123456789abcdef\",\"code\":\"54321\",\"activity\":\"nex\","
			+ "\"members\":[{\"id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"name\":\"Erhva\",\"mine\":true,\"leader\":true,\"chapter\":\"Holy Chaos\"}]},"
			+ "\"invites\":[],"
			+ "\"join_requests\":[{\"id\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"name\":\"Harohad\",\"activity\":\"Nex\","
			+ "\"combat\":110,\"skills\":{\"Agility\":60},\"requirement_warning\":\"70 Agility, 70 Hitpoints\"}],"
			+ "\"messages\":[]"
			+ "}";
		HolyEmpirePartyClient.Snapshot snap = HolyEmpirePartyClient.parse(
			new com.google.gson.JsonParser().parse(json).getAsJsonObject());
		assertEquals(1, snap.joinRequests.size());
		assertEquals("70 Agility, 70 Hitpoints", snap.joinRequests.get(0).requirementWarning);

		assertFalse(FederationPlugin.hasAccountConsent(null, "Harohad"));
		String saved = FederationPlugin.addAccountConsent("", "Harohad");
		assertTrue(FederationPlugin.hasAccountConsent(saved, "harohad"));
		assertFalse(FederationPlugin.hasAccountConsent(saved, "Erhva"));
		String saved2 = FederationPlugin.addAccountConsent(saved, "Erhva");
		assertTrue(FederationPlugin.hasAccountConsent(saved2, "Harohad"));
		assertTrue(FederationPlugin.hasAccountConsent(saved2, "Erhva"));
	}
}
