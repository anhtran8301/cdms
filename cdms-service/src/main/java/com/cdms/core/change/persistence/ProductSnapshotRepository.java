package com.cdms.core.change.persistence;

import java.util.Optional;

import com.cdms.core.change.domain.ProductSnapshot;

public interface ProductSnapshotRepository {

    Optional<ProductSnapshot> findById(int productId);

    void insert(ProductSnapshot snapshot);

    void update(ProductSnapshot snapshot);

    long count();
}