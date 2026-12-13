package com.cdms.inventory.product.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.query.ProductQuery;

public interface ProductRepository {

    Product insert(
            ProductDetails details,
            Instant now
    );

    Optional<Product> findById(int productId);

    Optional<Product> findByIdForUpdate(int productId);

    Optional<Product> findByPartnerSku(String partnerSku);

    List<Product> findAll(
            int pageIndex,
            int pageSize
    );

    Product update(Product product);

    long count();

    List<Product> search(ProductQuery query);
}