package com.uie.manager.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * 用户账号。
 *
 * <p>角色：
 * <ul>
 *   <li>ADMIN 超级管理员：查看所有用户资料与管理账号</li>
 *   <li>MENTOR 导师：拥有自己的实验数据，同时可查看名下学生的实验进展</li>
 *   <li>STUDENT 学生：注册时挂在某位导师名下，拥有自己的实验数据</li>
 * </ul>
 * 每位用户的数据通过各业务表的 owner_id 列做隔离（相当于各自的"数据库"）。</p>
 */
@Entity
@Table(name = "app_user", uniqueConstraints = @UniqueConstraint(columnNames = "username"))
public class User {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_MENTOR = "MENTOR";
    public static final String ROLE_STUDENT = "STUDENT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String username;

    /** BCrypt 哈希，永不保存明文 */
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash = "";

    @Column(name = "display_name", length = 100)
    private String displayName = "";

    @Column(nullable = false, length = 20)
    private String role = ROLE_STUDENT;

    /** 学生所属导师的 user id；导师与管理员为 null */
    @Column(name = "mentor_id")
    private Long mentorId;

    @Column(length = 120)
    private String email = "";

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public Long getMentorId() { return mentorId; }
    public void setMentorId(Long mentorId) { this.mentorId = mentorId; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public boolean isAdmin() { return ROLE_ADMIN.equals(role); }
    public boolean isMentor() { return ROLE_MENTOR.equals(role); }
    public boolean isStudent() { return ROLE_STUDENT.equals(role); }
}
