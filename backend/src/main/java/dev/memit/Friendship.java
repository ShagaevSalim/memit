package dev.memit;
import jakarta.persistence.*;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames={"ownerId","friendId"}))
public class Friendship {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 public Long ownerId,friendId;
 public String status;
 protected Friendship(){} public Friendship(Long ownerId,Long friendId){this(ownerId,friendId,"ACCEPTED");}
 public Friendship(Long ownerId,Long friendId,String status){this.ownerId=ownerId;this.friendId=friendId;this.status=status;}
 public boolean accepted(){return status==null||"ACCEPTED".equals(status);}
}
