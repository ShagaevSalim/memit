package dev.memit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:test","spring.jpa.hibernate.ddl-auto=create-drop"}) @AutoConfigureMockMvc
class ApiTest {
 @Autowired MockMvc mvc; @Autowired PhotoRepository photos; @Autowired ImageService images;@Autowired AccountService accounts;@Autowired FriendRepository friends;
 @Test void recipientCanDeclineButSenderCannotAccept() throws Exception {
  DemoUser sender=accounts.register("requestsender","Sender","password123"),recipient=accounts.register("requesttarget","Target","password123");
  String senderToken=accounts.login(sender),recipientToken=accounts.login(recipient);
  String json=mvc.perform(post("/api/friends").header("Authorization","Bearer "+senderToken).contentType("application/json").content("{\"username\":\"requesttarget\"}")) .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  long id=new com.fasterxml.jackson.databind.ObjectMapper().readTree(json).get("id").asLong();
  org.junit.jupiter.api.Assertions.assertFalse(friends.acceptedBetween(sender.id,recipient.id));
  mvc.perform(post("/api/friends/requests/"+id+"/accept").header("Authorization","Bearer "+senderToken)).andExpect(status().isForbidden());
  mvc.perform(post("/api/friends/requests/"+id+"/decline").header("Authorization","Bearer "+recipientToken)).andExpect(status().isOk());
  mvc.perform(get("/api/friends/requests").header("Authorization","Bearer "+senderToken)).andExpect(jsonPath("$.outgoing.length()").value(0));
  mvc.perform(post("/api/friends/requests/"+id+"/accept").header("Authorization","Bearer "+recipientToken)).andExpect(status().isNotFound());
 }
 @Test void composedJpegIsStoredByteForByte() throws Exception {
  DemoUser sender=accounts.register("composedsender","Sender","password123"),recipient=accounts.register("composedrecipient","Recipient","password123");
  String token=accounts.login(sender);friends.save(new Friendship(sender.id,recipient.id));
  var bytes=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(96,96,BufferedImage.TYPE_INT_RGB),"jpeg",bytes);
  byte[] original=bytes.toByteArray();
  mvc.perform(multipart("/api/photos").file(new MockMultipartFile("file","meme.jpg","image/jpeg",original)).param("senderId",sender.id.toString()).param("recipientId",recipient.id.toString()).param("overlayText","ГОТОВО").param("filter","BLACK_AND_WHITE").header("Authorization","Bearer "+token).header("X-Memit-Precomposed","1"))
   .andExpect(status().isCreated()).andExpect(jsonPath("$.overlayText").value("ГОТОВО"));
  Photo saved=photos.findFirstByRecipientIdOrderByCreatedAtDescIdDesc(recipient.id).orElseThrow();
  org.junit.jupiter.api.Assertions.assertArrayEquals(original,java.nio.file.Files.readAllBytes(images.root.resolve(saved.imagePath)));
  java.nio.file.Files.delete(images.root.resolve(saved.imagePath));
 }
 @Test void flow() throws Exception {
  String a=mvc.perform(post("/api/auth/register").contentType("application/json").content("{\"username\":\"anya\",\"displayName\":\"Аня\",\"password\":\"password123\"}")) .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
  String b=mvc.perform(post("/api/auth/register").contentType("application/json").content("{\"username\":\"maxim\",\"displayName\":\"Максим\",\"password\":\"password123\"}")) .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
  var mapper=new com.fasterxml.jackson.databind.ObjectMapper();String token=mapper.readTree(a).get("token").asText();String recipient=mapper.readTree(b).get("id").asText();String sender=mapper.readTree(a).get("id").asText();String otherToken=mapper.readTree(b).get("token").asText();
  String invitation=mvc.perform(post("/api/friends").header("Authorization","Bearer "+token).contentType("application/json").content("{\"username\":\"maxim\"}")) .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  String requestId=mapper.readTree(invitation).get("id").asText();
  mvc.perform(get("/api/friends").header("Authorization","Bearer "+token)).andExpect(jsonPath("$.length()").value(0));
  mvc.perform(get("/api/friends/requests").header("Authorization","Bearer "+otherToken)).andExpect(jsonPath("$.incoming[0].id").value(Long.valueOf(requestId)));
  mvc.perform(post("/api/friends/requests/"+requestId+"/accept").header("Authorization","Bearer "+otherToken)).andExpect(status().isOk());
  mvc.perform(get("/api/friends").header("Authorization","Bearer "+token)).andExpect(jsonPath("$[0].username").value("maxim"));
  mvc.perform(get("/api/friends").header("Authorization","Bearer "+otherToken)).andExpect(jsonPath("$[0].username").value("anya"));
  mvc.perform(post("/api/reward/claim").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.item").value("STARTER_FRAME"));
  mvc.perform(post("/api/reward/claim").header("Authorization","Bearer "+token)).andExpect(status().isConflict());
  Long last=null;
  for(int i=0;i<2;i++){
   var bytes=new ByteArrayOutputStream();
   ImageIO.write(new BufferedImage(i==0?320:480,i==0?480:320,BufferedImage.TYPE_INT_RGB),"png",bytes);
   mvc.perform(multipart("/api/photos").file(new MockMultipartFile("file","x.png","image/png",bytes.toByteArray())).param("senderId",sender).param("recipientId",recipient).param("overlayText","Привет!").param("filter","ORIGINAL").param("visualOverlay","STARTER_FRAME").header("Authorization","Bearer "+token)).andExpect(status().isCreated()).andExpect(jsonPath("$.overlayText").value("Привет!")).andExpect(jsonPath("$.filter").value("ORIGINAL")).andExpect(jsonPath("$.visualOverlay").value("STARTER_FRAME"));
   Photo p=photos.findFirstByRecipientIdOrderByCreatedAtDescIdDesc(Long.valueOf(recipient)).orElseThrow();last=p.id;
   org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.size(images.root.resolve(p.imagePath))>0);
   mvc.perform(get("/api/photos/"+p.id+"/image").header("Authorization","Bearer "+otherToken)).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
   BufferedImage output=ImageIO.read(images.root.resolve(p.imagePath).toFile());
   org.junit.jupiter.api.Assertions.assertEquals(320,output.getWidth());
   org.junit.jupiter.api.Assertions.assertEquals(320,output.getHeight());
   byte[] first=mvc.perform(get("/api/photos/"+p.id+"/image").header("Authorization","Bearer "+token)).andReturn().getResponse().getContentAsByteArray();
   byte[] second=mvc.perform(get("/api/photos/"+p.id+"/image").header("Authorization","Bearer "+token)).andReturn().getResponse().getContentAsByteArray();
   org.junit.jupiter.api.Assertions.assertArrayEquals(first,second);
   java.nio.file.Files.delete(images.root.resolve(p.imagePath));
  }
  mvc.perform(get("/api/photos/latest").param("userId",recipient).header("Authorization","Bearer "+otherToken)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(last));
  mvc.perform(get("/api/photos/latest").param("userId",sender).header("Authorization","Bearer "+otherToken)).andExpect(status().isForbidden());
  mvc.perform(multipart("/api/photos").file(new MockMultipartFile("file","x.png","image/png",new byte[]{1,2})).param("senderId",sender).param("recipientId",recipient).header("Authorization","Bearer "+token)).andExpect(status().isBadRequest());
 }
}
