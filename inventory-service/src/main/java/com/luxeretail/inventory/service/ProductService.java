package com.luxeretail.inventory.service;

import com.luxeretail.inventory.dto.*;
import com.luxeretail.inventory.entity.Product;
import com.luxeretail.inventory.exception.*;
import com.luxeretail.inventory.repository.ProductRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    // Create a new product
    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {

        String sku = normalizeSku(request.sku());

        if (productRepository.existsBySku(sku)) {
            throw new DuplicateSkuException(
                "A product with SKU " + sku + " already exists."
            );
        }

        Product product = new Product();

        product.setSku(sku);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setCurrencyCode(request.currencyCode());
        product.setStockQuantity(request.stockQuantity());
        product.setActive(true);

        Product savedProduct = productRepository.save(product);

        return toResponse(savedProduct);
    }

    // Retrieve all active products
    @Transactional(readOnly = true)
    public List<ProductResponse> getAllProducts() {

        return productRepository.findAllByActiveTrueOrderByIdAsc()
            .stream()
            .map(this::toResponse)
            .toList();
    }

    // Retrieve one active product
    @Transactional(readOnly = true)
    public ProductResponse getProduct(Long id) {

        Product product = findActiveProduct(id);

        return toResponse(product);
    }

    // Update an existing product
    @Transactional
    public ProductResponse updateProduct(
        Long id,
        UpdateProductRequest request
    ) {

        Product product = findActiveProduct(id);

        String sku = normalizeSku(request.sku());

        if (!sku.equals(product.getSku())
                && productRepository.existsBySkuAndIdNot(sku, id)) {

            throw new DuplicateSkuException(
                "A product with SKU " + sku + " already exists."
            );
        }

        product.setSku(sku);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setCurrencyCode(request.currencyCode());
        product.setStockQuantity(request.stockQuantity());

        Product updatedProduct = productRepository.save(product);

        return toResponse(updatedProduct);
    }

    // Deactivate a product instead of permanently deleting it
    @Transactional
    public void deactivateProduct(Long id) {

        Product product = findActiveProduct(id);

        product.setActive(false);

        productRepository.save(product);
    }

    // Check available stock
    @Transactional(readOnly = true)
    public StockResponse getStock(Long id) {

        Product product = findActiveProduct(id);

        return new StockResponse(
            product.getId(),
            product.getSku(),
            product.getStockQuantity()
        );
    }

    // Reserve stock for an order
    @Transactional
    public StockReservationResponse reserveStock(
        Long productId,
        Integer quantity
    ) {

        Product product = findActiveProduct(productId);

        int updatedRows = productRepository.reserveStock(
            productId,
            quantity,
            Instant.now()
        );

        if (updatedRows == 0) {

            if (productRepository.findByIdAndActiveTrue(productId).isEmpty()) {
                throw new ResourceNotFoundException(
                    "Product with ID " + productId + " was not found."
                );
            }

            throw new InsufficientStockException(
                "Insufficient stock for product ID " + productId + "."
            );
        }

        Product updatedProduct = findActiveProduct(productId);

        return new StockReservationResponse(
            updatedProduct.getId(),
            updatedProduct.getSku(),
            quantity,
            updatedProduct.getStockQuantity()
        );
    }

    // Find a product or return an error
    private Product findActiveProduct(Long id) {

        return productRepository.findByIdAndActiveTrue(id)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product with ID " + id + " was not found."
            ));
    }

    // Standardise SKU values
    private String normalizeSku(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    // Convert database entity into API response
    private ProductResponse toResponse(Product product) {

        return new ProductResponse(
            product.getId(),
            product.getSku(),
            product.getName(),
            product.getDescription(),
            product.getPrice(),
            product.getCurrencyCode(),
            product.getStockQuantity(),
            product.isActive(),
            product.getCreatedAt(),
            product.getUpdatedAt()
        );
    }
}