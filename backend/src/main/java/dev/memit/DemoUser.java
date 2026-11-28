package dev.memit;
import jakarta.persistence.*;
@Entity @Table(name="users",uniqueConstraints=@UniqueConstraint(columnNames="username"))
public class DemoUser {
 @Id @GeneratedValue(strategy=GenerationType.SEQUENCE,generator="user_seq") @SequenceGenerator(name="user_seq",sequenceName="memit_user_seq",initialValue=1000,allocationSize=1) public Long id;
 @Column(nullable=false,unique=true) public String username;
 public String displayName;
 @com.fasterxml.jackson.annotation.JsonIgnore public String passwordHash;
 @com.fasterxml.jackson.annotation.JsonIgnore public String sessionHash;
 public boolean rewardClaimed, plusDemo;
 protected DemoUser() {} public DemoUser(String username,String name,String passwordHash){this.username=username;this.displayName=name;this.passwordHash=passwordHash;}
}
