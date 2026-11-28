package dev.memit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;
public interface PhotoRepository extends JpaRepository<Photo,Long> {
 Optional<Photo> findFirstByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientId);
 List<Photo> findByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientId);
 List<Photo> findBySenderIdOrderByCreatedAtDescIdDesc(Long senderId);
 List<Photo> findBySenderIdOrRecipientIdOrderByCreatedAtDescIdDesc(Long senderId,Long recipientId);
}
