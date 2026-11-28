package dev.memit;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.core.io.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
@RestController @RequestMapping("/api")
public class ApiController {
 private final UserRepository users; private final PhotoRepository photos;private final ImageService images;private final AccountService auth;private final FriendRepository friends;
 public ApiController(UserRepository u,PhotoRepository p,ImageService i,AccountService a,FriendRepository f){users=u;photos=p;images=i;auth=a;friends=f;}
 @GetMapping("/health") public Map<String,String> health(){return Map.of("status","UP");}
 @GetMapping("/users") public Object users(HttpServletRequest request){auth.current(request);return users.findAll(org.springframework.data.domain.Sort.by("id"));}
 void check(Long id){if(!users.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Пользователь не найден: "+id);}
 record Metadata(Long id,Long senderId,Long recipientId,String overlayText,String filter,String visualOverlay,String imageUrl,Instant createdAt){}
 Metadata dto(Photo p){return new Metadata(p.id,p.senderId,p.recipientId,p.overlayText,p.filter,p.visualOverlay,"/api/photos/"+p.id+"/image",p.createdAt);}
 @PostMapping(value="/photos",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
 public Metadata upload(HttpServletRequest request,@RequestParam MultipartFile file,@RequestParam Long senderId,@RequestParam Long recipientId,@RequestParam(required=false) String overlayText,@RequestParam(required=false) String filter,@RequestParam(required=false) String visualOverlay,@RequestHeader(value="X-Memit-Precomposed",required=false) String precomposed) throws java.io.IOException {
  DemoUser owner=auth.own(request,senderId);check(recipientId);if(!friends.acceptedBetween(senderId,recipientId))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Получатель должен принять заявку в близкие");if(visualOverlay!=null&&(!visualOverlay.equals("STARTER_FRAME")||!owner.rewardClaimed))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Рамка недоступна");Photo p=new Photo();p.senderId=senderId;p.recipientId=recipientId;if("1".equals(precomposed))images.storeComposed(file,p,overlayText,filter);else images.process(file,p,overlayText,filter,visualOverlay);p.createdAt=Instant.now();
  try {return dto(photos.saveAndFlush(p));} catch(RuntimeException e){Files.deleteIfExists(images.root.resolve(p.imagePath));throw e;}
 }
 @GetMapping("/photos/latest") public Metadata latest(HttpServletRequest request,@RequestParam Long userId){auth.own(request,userId);return dto(photos.findFirstByRecipientIdOrderByCreatedAtDescIdDesc(userId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"У пользователя пока нет фотографий")));}
 @GetMapping("/photos") public List<Metadata> gallery(HttpServletRequest request,@RequestParam Long userId,@RequestParam(defaultValue="all") String type){
  auth.own(request,userId);
  List<Photo> selected=switch(type){
   case "all" -> photos.findBySenderIdOrRecipientIdOrderByCreatedAtDescIdDesc(userId,userId);
   case "sent" -> photos.findBySenderIdOrderByCreatedAtDescIdDesc(userId);
   case "received" -> photos.findByRecipientIdOrderByCreatedAtDescIdDesc(userId);
   default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Неизвестный тип галереи");
  };
  return selected.stream().map(this::dto).toList();
 }
 @GetMapping("/photos/{id}/image") public ResponseEntity<Resource> image(HttpServletRequest request,@PathVariable Long id){Photo p=photos.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Фотография не найдена"));Long userId=auth.current(request).id;if(!userId.equals(p.senderId)&&!userId.equals(p.recipientId))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Нет доступа");Path path=images.root.resolve(p.imagePath).normalize();if(!path.startsWith(images.root)||!Files.isRegularFile(path))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Файл не найден");return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noCache()).body(new FileSystemResource(path));}
}
