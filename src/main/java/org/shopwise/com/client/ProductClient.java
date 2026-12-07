package org.shopwise.com.client;

import org.shopwise.com.dto.ProductResponse;
import org.shopwise.com.exception.ProductNotFoundException;
import org.shopwise.com.exception.ProductServiceException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class ProductClient {
    private final RestClient restClient;

    public ProductClient(RestClient productRestClient) {
        this.restClient = productRestClient;
    }

    public ProductResponse getProduct(String productId) {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            throw new IllegalStateException(
                    "No authenticated JWT available for Product Service call");
        }

        String accessToken =  jwtAuthentication.getToken().getTokenValue();

        try {
            return restClient.get()
                    .uri("http://PRODUCT-SERVICE/api/products/{id}", productId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(ProductResponse.class);

        } catch (RestClientException ex) {
            throw new ProductServiceException(
                    "Unable to communicate with Product Service", ex);
        }
    }
}
