package com.moham.cv_analyzer.repository;

import com.moham.cv_analyzer.model.CvProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CvProfileRepository extends JpaRepository<CvProfile, Long> {

    Optional<CvProfile> findByIdAndOwner_Id(Long id, Long ownerId);

    /** All profiles of one owner, newest first. */
    List<CvProfile> findByOwner_IdOrderByCreatedAtDescIdDesc(Long ownerId);

    /** Deletes every profile of one owner (account deletion). */
    long deleteByOwner_Id(Long ownerId);
}
