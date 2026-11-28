package dev.memit;
import jakarta.persistence.*;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames={"ownerId","friendId"}))
public class Friendship {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public Long ownerId,friendId;
 protected Friendship(){} public Friendship(Long ownerId,Long friendId){this.ownerId=ownerId;this.friendId=friendId;}
}
