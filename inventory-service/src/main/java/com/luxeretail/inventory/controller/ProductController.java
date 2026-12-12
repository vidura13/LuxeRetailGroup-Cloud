package com.luxeretail.inventory.controller;

import com.luxeretail.inventory.dto.*;
import com.luxeretail.inventory.service.ProductService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    // Create a product
    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
        @Valid @RequestBody CreateProductRequest request
    ) {

        ProductResponse response = productService.createProduct(request);

        return ResponseEntity
            .created(URI.create("/api/products/" + response.id()))
            .body(response);
    }

    // Retrieve all products
    @GetMapping
    public ResponseEntity<List<ProductResponse>> getAllProducts() {

        return ResponseEntity.ok(productService.getAllProducts());
    }

    // Retrieve a product by ID
    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProduct(
        @PathVariable Long id
    ) {

        return ResponseEntity.ok(productService.getProduct(id));
    }

    // Update a product
    @PutMapping("/{id}")
    public ResponseEntity<ProductResponse> updateProduct(
        @PathVariable Long id,
        @Valid @RequestBody UpdateProductRequest request
    ) {

        return ResponseEntity.ok(
            productService.updateProduct(id, request)
        );
    }

    // Deactivate a product
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateProduct(
        @PathVariable Long id
    ) {

        productService.deactivateProduct(id);

        return ResponseEntity.noContent().build();
    }

    // Check stock availability
    @GetMapping("/{id}/stock")
    public ResponseEntity<StockResponse> getStock(
        @PathVariable Long id
    ) {

        return ResponseEntity.ok(productService.getStock(id));
    }

    // Reserve stock
    @PostMapping("/{id}/reservations")
    public ResponseEntity<StockReservationResponse> reserveStock(
        @PathVariable Long id,
        @Valid @RequestBody ReserveStockRequest request
    ) {

        return ResponseEntity.ok(
            productService.reserveStock(id, request.quantity())
        );
    }
}