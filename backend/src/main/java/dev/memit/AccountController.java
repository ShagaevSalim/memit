package dev.memit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
@RestController @RequestMapping("/api")
public class AccountController {
 private final AccountService auth;private final UserRepository users;private final FriendRepository friends;
 public AccountController(AccountService auth,UserRepository users,FriendRepository friends){this.auth=auth;this.users=users;this.friends=friends;}
 record Credentials(String username,String displayName,String password){}
 record Session(Long id,String username,String displayName,String token){}
 record Friend(Long id,String username,String displayName){}
 record Invitation(Long id,Friend user){}
 record Invitations(List<Invitation> incoming,List<Invitation> outgoing){}
 @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED) public Session register(@RequestBody Credentials input){DemoUser user=auth.register(input.username,input.displayName,input.password);return session(user);}
 @PostMapping("/auth/login") public Session login(@RequestBody Credentials input){DemoUser user=users.findByUsername(input.username==null?"":input.username.toLowerCase(Locale.ROOT)).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Неверный логин или пароль"));if(!auth.passwordMatches(user,input.password))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Неверный логин или пароль");return session(user);}
 private Session session(DemoUser user){return new Session(user.id,user.username,user.displayName,auth.login(user));}
 @GetMapping("/me") public DemoUser me(HttpServletRequest request){return auth.current(request);}
 @PostMapping("/auth/logout") public void logout(HttpServletRequest request){DemoUser user=auth.current(request);user.sessionHash=null;users.save(user);}
 private Friend friend(Long id){return users.findById(id).map(u->new Friend(u.id,u.username,u.displayName)).orElse(null);}
 private List<Friendship> links(Long id){return friends.findByOwnerIdOrFriendId(id,id);}
 private long acceptedCount(Long id){return links(id).stream().filter(Friendship::accepted).map(f->f.ownerId.equals(id)?f.friendId:f.ownerId).distinct().count();}
 @GetMapping("/friends") public List<Friend> friends(HttpServletRequest request){Long id=auth.current(request).id;return links(id).stream().filter(Friendship::accepted).map(f->friend(f.ownerId.equals(id)?f.friendId:f.ownerId)).filter(Objects::nonNull).distinct().toList();}
 @GetMapping("/friends/requests") public Invitations requests(HttpServletRequest request){Long id=auth.current(request).id;List<Invitation> incoming=new ArrayList<>(),outgoing=new ArrayList<>();for(Friendship link:links(id)){if(link.accepted())continue;if(link.friendId.equals(id))incoming.add(new Invitation(link.id,friend(link.ownerId)));else outgoing.add(new Invitation(link.id,friend(link.friendId)));}return new Invitations(incoming,outgoing);}
 @PostMapping("/friends") public Invitation add(HttpServletRequest request,@RequestBody Map<String,String> body){DemoUser owner=auth.current(request);DemoUser other=users.findByUsername(body.getOrDefault("username","").toLowerCase(Locale.ROOT)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Пользователь не найден"));if(other.id.equals(owner.id))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Нельзя добавить себя");if(!owner.plusDemo&&acceptedCount(owner.id)>=5)throw new ResponseStatusException(HttpStatus.CONFLICT,"Доступно 5 друзей; откройте демоверсию Plus");for(Friendship link:links(owner.id))if(link.ownerId.equals(other.id)||link.friendId.equals(other.id))throw new ResponseStatusException(HttpStatus.CONFLICT,link.accepted()?"Вы уже близкие":"Заявка уже отправлена или ожидает вашего ответа");return new Invitation(friends.save(new Friendship(owner.id,other.id,"PENDING")).id,friend(other.id));}
 @PostMapping("/friends/requests/{id}/accept") @Transactional public Friend accept(HttpServletRequest request,@PathVariable Long id){DemoUser me=auth.current(request);Friendship link=friends.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Заявка не найдена"));if(!link.friendId.equals(me.id)||link.accepted())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Нельзя принять эту заявку");DemoUser sender=users.findById(link.ownerId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Пользователь не найден"));if(!me.plusDemo&&acceptedCount(me.id)>=5||!sender.plusDemo&&acceptedCount(sender.id)>=5)throw new ResponseStatusException(HttpStatus.CONFLICT,"У одного из вас нет свободных мест в круге");link.status="ACCEPTED";friends.save(link);return friend(sender.id);}
 @PostMapping("/friends/requests/{id}/decline") public Map<String,Boolean> decline(HttpServletRequest request,@PathVariable Long id){Long me=auth.current(request).id;Friendship link=friends.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Заявка не найдена"));if(!link.friendId.equals(me)||link.accepted())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Нельзя отклонить эту заявку");friends.delete(link);return Map.of("declined",true);}
 @PostMapping("/reward/claim") public Map<String,Object> claim(HttpServletRequest request){DemoUser user=auth.current(request);if(user.rewardClaimed)throw new ResponseStatusException(HttpStatus.CONFLICT,"Награда уже получена");user.rewardClaimed=true;users.save(user);return Map.of("item","STARTER_FRAME","claimed",true);}
 @GetMapping("/inventory") public List<String> inventory(HttpServletRequest request){DemoUser user=auth.current(request);return user.rewardClaimed?List.of("STARTER_FRAME"):List.of();}
 @PostMapping("/plus/demo") public Map<String,Object> plus(HttpServletRequest request){DemoUser user=auth.current(request);user.plusDemo=true;users.save(user);return Map.of("active",true,"payment","none");}
}
