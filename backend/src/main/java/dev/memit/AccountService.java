package dev.memit;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.spec.PBEKeySpec;
import java.util.*;
import javax.crypto.SecretKeyFactory;

@Service
public class AccountService {
 private final UserRepository users;
 private final SecureRandom random=new SecureRandom();
 public AccountService(UserRepository users){this.users=users;}
 static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 private String password(String value,String salt){try{byte[] bytes=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(value.toCharArray(),HexFormat.of().parseHex(salt),120000,256)).getEncoded();return salt+":"+HexFormat.of().formatHex(bytes);}catch(Exception e){throw new IllegalStateException(e);}}
 public DemoUser register(String username,String name,String password){
  if(username==null||!username.matches("[a-zA-Z0-9_]{3,24}")||name==null||name.isBlank()||name.length()>60||password==null||password.length()<8||password.length()>128)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Проверьте имя, логин и пароль (от 8 символов)");
  String login=username.toLowerCase(Locale.ROOT);
  if(users.findByUsername(login).isPresent())throw new ResponseStatusException(HttpStatus.CONFLICT,"Логин занят");
  byte[] salt=new byte[16];random.nextBytes(salt);
  return users.save(new DemoUser(login,name.trim(),password(password,HexFormat.of().formatHex(salt))));
 }
 public boolean passwordMatches(DemoUser user,String value){if(value==null||user.passwordHash==null)return false;String salt=user.passwordHash.split(":")[0];return MessageDigest.isEqual(user.passwordHash.getBytes(StandardCharsets.UTF_8),password(value,salt).getBytes(StandardCharsets.UTF_8));}
 public String login(DemoUser user){byte[] bytes=new byte[32];random.nextBytes(bytes);String token=HexFormat.of().formatHex(bytes);user.sessionHash=hash(token);users.save(user);return token;}
 public DemoUser current(HttpServletRequest request){String header=request.getHeader("Authorization");if(header==null||!header.startsWith("Bearer "))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Войдите в аккаунт");return users.findBySessionHash(hash(header.substring(7))).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Войдите в аккаунт"));}
 public DemoUser own(HttpServletRequest request,Long id){DemoUser user=current(request);if(!user.id.equals(id))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Нет доступа");return user;}
}
