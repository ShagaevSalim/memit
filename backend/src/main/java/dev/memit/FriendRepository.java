package dev.memit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface FriendRepository extends JpaRepository<Friendship,Long>{
 List<Friendship> findByOwnerId(Long ownerId);
 boolean existsByOwnerIdAndFriendId(Long ownerId,Long friendId);
}
