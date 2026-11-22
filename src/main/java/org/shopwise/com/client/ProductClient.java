package org.shopwise.com.client;

import org.shopwise.com.dto.ProductResponse;
import org.shopwise.com.exception.ProductNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class ProductClient {
    private final RestClient restClient;

    public ProductClient(RestClient productRestClient) {
        this.restClient = productRestClient;
    }

    public ProductResponse getProduct(String productId) {

        try {
            return restClient.get()
                    .uri("http://PRODUCT-SERVICE/api/products/{id}",  productId)
                    .retrieve()
                    .body(ProductResponse.class);

        } catch (HttpClientErrorException.NotFound ex) {
            throw new ProductNotFoundException(
                    "Product not found: " + productId);
        }
    }
}
