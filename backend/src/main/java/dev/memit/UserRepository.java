package dev.memit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface UserRepository extends JpaRepository<DemoUser,Long> {
 Optional<DemoUser> findByUsername(String username);
 Optional<DemoUser> findBySessionHash(String sessionHash);
}
