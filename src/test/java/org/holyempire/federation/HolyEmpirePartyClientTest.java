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
}
