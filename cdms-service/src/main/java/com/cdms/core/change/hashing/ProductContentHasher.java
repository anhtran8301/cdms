package com.cdms.core.change.hashing;

import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.normalization.CanonicalProductSerializer;

@Component
public class ProductContentHasher {

    private final CanonicalProductSerializer serializer;

    private final Sha256Hasher hasher;

    public ProductContentHasher(
            CanonicalProductSerializer serializer,
            Sha256Hasher hasher
    ) {

        this.serializer = serializer;
        this.hasher = hasher;
    }

    public String hash(ProductDto product) {

        String canonicalPayload =
                serializer.serialize(product);

        return hasher.hash(canonicalPayload);
    }
}