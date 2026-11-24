
package com.moham.cv_analyzer.model;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "cv_profiles")
public class CvProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_data", columnDefinition = "TEXT", nullable = false)
    private String profileData;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CvProfile() {
    }

    public CvProfile(String profileData) {
        this.profileData = profileData;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getProfileData() {
        return profileData;
    }

    public void setProfileData(String profileData) {
        this.profileData = profileData;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
