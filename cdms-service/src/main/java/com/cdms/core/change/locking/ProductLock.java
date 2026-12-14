package com.cdms.core.change.locking;

public interface ProductLock {

    void acquire(int productId);
}