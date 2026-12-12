package com.luxeretail.order.service;

import com.luxeretail.order.dto.*;
import com.luxeretail.order.entity.CustomerOrder;
import com.luxeretail.order.repository.OrderRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final RestClient inventoryRestClient;

    public OrderService(
            OrderRepository orderRepository,
            RestClient inventoryRestClient) {

        this.orderRepository = orderRepository;
        this.inventoryRestClient = inventoryRestClient;
    }

    public OrderResponse createOrder(CreateOrderRequest request) {

        // Step 1: Retrieve product information from Inventory Service
        InventoryProductResponse product = getProduct(request.productId());

        // Step 2: Create a pending order
        CustomerOrder order = CustomerOrder.createPending(
                product.id(),
                product.sku(),
                product.name(),
                request.quantity(),
                product.price(),
                product.currencyCode()
        );

        order = orderRepository.save(order);

        // Step 3: Request stock reservation
        try {

            reserveStock(product.id(), request.quantity());

            // Step 4: Confirm order after successful reservation
            order.confirm();

            return toResponse(orderRepository.save(order));

        } catch (ResponseStatusException ex) {

            // Record rejected orders for stock or product errors
            int status = ex.getStatusCode().value();

            if (status == 404 || status == 409) {
                order.reject();
                orderRepository.save(order);
            }

            throw ex;
        }
    }

    private InventoryProductResponse getProduct(Long productId) {

        try {
            InventoryProductResponse product = inventoryRestClient
                    .get()
                    .uri("/api/products/{id}", productId)
                    .retrieve()
                    .body(InventoryProductResponse.class);

            if (product == null || Boolean.FALSE.equals(product.active())) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found or inactive"
                );
            }

            return product;

        } catch (RestClientResponseException ex) {

            if (ex.getStatusCode().value() == 404) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                );
            }

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Inventory Service is unavailable"
            );

        } catch (RestClientException ex) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Could not connect to Inventory Service"
            );
        }
    }

    private void reserveStock(Long productId, Integer quantity) {

        try {
            inventoryRestClient
                    .post()
                    .uri("/api/products/{id}/reservations", productId)
                    .body(new ReserveStockRequest(quantity))
                    .retrieve()
                    .toBodilessEntity();

        } catch (RestClientResponseException ex) {

            if (ex.getStatusCode().value() == 409) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Insufficient stock for this order"
                );
            }

            if (ex.getStatusCode().value() == 404) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Product not found"
                );
            }

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Inventory Service could not process the reservation"
            );

        } catch (RestClientException ex) {

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Could not connect to Inventory Service"
            );
        }
    }

    public List<OrderResponse> getAllOrders() {

        return orderRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public OrderResponse getOrderById(Long id) {

        CustomerOrder order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Order not found"
                ));

        return toResponse(order);
    }

    private OrderResponse toResponse(CustomerOrder order) {

        return new OrderResponse(
                order.getId(),
                order.getProductId(),
                order.getProductSku(),
                order.getProductName(),
                order.getQuantity(),
                order.getUnitPrice(),
                order.getTotalAmount(),
                order.getCurrencyCode(),
                order.getStatus(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }
}