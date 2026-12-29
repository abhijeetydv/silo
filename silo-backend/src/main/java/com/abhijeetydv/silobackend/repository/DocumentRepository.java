package com.abhijeetydv.silobackend.repository;

import com.abhijeetydv.silobackend.model.DocumentRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DocumentRecord, UUID> {

    List<DocumentRecord> findByDefaultRoleNameInOrderByCreatedAtDesc(Collection<String> roleNames);

    long countByDefaultRoleId(Long roleId);

    Optional<DocumentRecord> findByContentHash(String contentHash);

    Optional<DocumentRecord> findByFileName(String fileName);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE DocumentRecord d SET d.uploadedBy = null WHERE d.uploadedBy.id = :userId")
    int clearUploadedBy(@Param("userId") Long userId);
}
