package com.abhijeetydv.silobackend.repository;

import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DocumentRecord, UUID> {

    List<DocumentRecord> findByDefaultRoleInOrderByCreatedAtDesc(Collection<Role> roles);
}
