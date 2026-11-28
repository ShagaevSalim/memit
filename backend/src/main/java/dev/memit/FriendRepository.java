package dev.memit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface FriendRepository extends JpaRepository<Friendship,Long>{
 List<Friendship> findByOwnerId(Long ownerId);
 List<Friendship> findByOwnerIdOrFriendId(Long ownerId,Long friendId);
 boolean existsByOwnerIdAndFriendId(Long ownerId,Long friendId);
 default boolean acceptedBetween(Long a,Long b){return findByOwnerIdOrFriendId(a,a).stream().anyMatch(f->f.accepted()&&(f.ownerId.equals(b)||f.friendId.equals(b)));}
}
