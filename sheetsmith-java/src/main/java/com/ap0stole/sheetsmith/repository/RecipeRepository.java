package com.ap0stole.sheetsmith.repository;

import com.ap0stole.sheetsmith.domain.entity.Recipe;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    /** A null owner asks for the recipes of an instance without accounts. */
    List<Recipe> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);
}
