
package com.luxeretail.product.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import com.luxeretail.product.model.Product;

public interface ProductRepository extends JpaRepository<Product, Long> {
}
