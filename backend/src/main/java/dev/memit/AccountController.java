package dev.memit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController @RequestMapping("/api")
public class AccountController {
 private final AccountService auth;private final UserRepository users;private final FriendRepository friends;
 public AccountController(AccountService auth,UserRepository users,FriendRepository friends){this.auth=auth;this.users=users;this.friends=friends;}
 record Credentials(String username,String displayName,String password){}
 record Session(Long id,String username,String displayName,String token){}
 record Friend(Long id,String username,String displayName){}
 @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED) public Session register(@RequestBody Credentials input){DemoUser user=auth.register(input.username,input.displayName,input.password);return session(user);}
 @PostMapping("/auth/login") public Session login(@RequestBody Credentials input){DemoUser user=users.findByUsername(input.username==null?"":input.username.toLowerCase(Locale.ROOT)).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Неверный логин или пароль"));if(!auth.passwordMatches(user,input.password))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Неверный логин или пароль");return session(user);}
 private Session session(DemoUser user){return new Session(user.id,user.username,user.displayName,auth.login(user));}
 @GetMapping("/me") public DemoUser me(HttpServletRequest request){return auth.current(request);}
 @PostMapping("/auth/logout") public void logout(HttpServletRequest request){DemoUser user=auth.current(request);user.sessionHash=null;users.save(user);}
 @GetMapping("/friends") public List<Friend> friends(HttpServletRequest request){Long id=auth.current(request).id;return friends.findByOwnerId(id).stream().map(f->users.findById(f.friendId).map(u->new Friend(u.id,u.username,u.displayName)).orElse(null)).filter(Objects::nonNull).toList();}
 @PostMapping("/friends") public Friend add(HttpServletRequest request,@RequestBody Map<String,String> body){DemoUser owner=auth.current(request);DemoUser other=users.findByUsername(body.getOrDefault("username","").toLowerCase(Locale.ROOT)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Пользователь не найден"));if(other.id.equals(owner.id))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Нельзя добавить себя");if(!friends.existsByOwnerIdAndFriendId(owner.id,other.id)){if(!owner.plusDemo&&friends.findByOwnerId(owner.id).size()>=5)throw new ResponseStatusException(HttpStatus.CONFLICT,"Доступно 5 друзей; откройте демоверсию Plus");friends.save(new Friendship(owner.id,other.id));}return new Friend(other.id,other.username,other.displayName);}
 @PostMapping("/reward/claim") public Map<String,Object> claim(HttpServletRequest request){DemoUser user=auth.current(request);if(user.rewardClaimed)throw new ResponseStatusException(HttpStatus.CONFLICT,"Награда уже получена");user.rewardClaimed=true;users.save(user);return Map.of("item","STARTER_FRAME","claimed",true);}
 @GetMapping("/inventory") public List<String> inventory(HttpServletRequest request){DemoUser user=auth.current(request);return user.rewardClaimed?List.of("STARTER_FRAME"):List.of();}
 @PostMapping("/plus/demo") public Map<String,Object> plus(HttpServletRequest request){DemoUser user=auth.current(request);user.plusDemo=true;users.save(user);return Map.of("active",true,"payment","none");}
}
