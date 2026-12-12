package com.finance.backend.categories;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryRepository repository;

    public CategoryController(CategoryRepository repository) {
        this.repository = repository;
    }

    /** Active categories in picker order. */
    @GetMapping
    public List<CategoryResponse> list() {
        return repository.findByArchivedAtIsNullOrderByPositionAscNameAsc().stream().map(CategoryResponse::of).toList();
    }
}
