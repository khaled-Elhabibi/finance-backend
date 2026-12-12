package com.finance.backend.categories;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    /** The categories offered for new transactions, in picker order. */
    List<Category> findByArchivedAtIsNullOrderByPositionAscNameAsc();
}
