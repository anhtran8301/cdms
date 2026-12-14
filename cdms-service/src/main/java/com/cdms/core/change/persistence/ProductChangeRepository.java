package com.cdms.core.change.persistence;

import java.util.List;

import com.cdms.core.change.domain.ProductChange;

public interface ProductChangeRepository {

    void insert(ProductChange change);

    List<ProductChange> findByProductId(int productId);

    long countByProductId(int productId);

    long count();
}