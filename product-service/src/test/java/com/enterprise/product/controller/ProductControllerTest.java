package com.enterprise.product.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.enterprise.product.dto.ProductResponse;
import com.enterprise.product.exception.GlobalExceptionHandler;
import com.enterprise.product.exception.DuplicateSkuException;
import com.enterprise.product.exception.ProductNotFoundException;
import com.enterprise.product.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProductController.class)
@Import(GlobalExceptionHandler.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    private ProductResponse response(UUID id) {
        return new ProductResponse(id, "SKU-1", "Keyboard", "Mechanical", "Accessories",
                new BigDecimal("99.99"), true, Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void createsProductAndReturns201() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.createProduct(any())).thenReturn(response(id));

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Keyboard","description":"Mechanical","category":"Accessories","price":99.99}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.sku").value("SKU-1"));
    }

    @Test
    void duplicateSkuReturns409() throws Exception {
        when(productService.createProduct(any())).thenThrow(new DuplicateSkuException("A product with this SKU already exists"));

        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":99.99}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A product with this SKU already exists"));
    }

    @Test
    void retrievesProductById() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.getProductById(id)).thenReturn(response(id));

        mockMvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Keyboard"));
    }

    @Test
    void returns404ForMissingProduct() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.getProductById(id)).thenThrow(new ProductNotFoundException("Active product not found"));

        mockMvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Active product not found"));
    }

    @Test
    void paginatesAndSortsActiveProducts() throws Exception {
        UUID id = UUID.randomUUID();
        PageRequest pageable = PageRequest.of(1, 5, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "name"));
        when(productService.getAllProducts(any())).thenReturn(new PageImpl<>(List.of(response(id)), pageable, 6));

        mockMvc.perform(get("/api/products?page=1&size=5&sort=name,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sku").value("SKU-1"))
                .andExpect(jsonPath("$.totalElements").value(6));

        verify(productService).getAllProducts(any());
    }

    @Test
    void rejectsInvalidPriceAndMandatoryFields() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"","name":"","category":"","price":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.sku").exists())
                .andExpect(jsonPath("$.validationErrors.name").exists())
                .andExpect(jsonPath("$.validationErrors.category").exists())
                .andExpect(jsonPath("$.validationErrors.price").exists());
    }

    @Test
    void updatesProductAndReturns200() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.updateProduct(eq(id), any())).thenReturn(response(id));

        mockMvc.perform(put("/api/products/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":99.99}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("SKU-1"));
    }

    @Test
    void deactivatesProductAndReturns204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/api/products/{id}", id))
                .andExpect(status().isNoContent());

        verify(productService).deactivateProduct(id);
    }

    @Test
    void unexpectedExceptionReturnsSafe500() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.getProductById(id)).thenThrow(new RuntimeException("sensitive SQL details"));

        mockMvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SQL"))));
    }

    @Test
    void malformedUuidReturns400ForGetPutAndDelete() throws Exception {
        mockMvc.perform(get("/api/products/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));

        mockMvc.perform(put("/api/products/not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":10.50}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));

        mockMvc.perform(delete("/api/products/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));
    }

    @Test
    void negativePageReturns400() throws Exception {
        mockMvc.perform(get("/api/products?page=-1&size=20&sort=name,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pageSizeGreaterThan100Returns400() throws Exception {
        mockMvc.perform(get("/api/products?page=0&size=101&sort=name,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void zeroPageSizeReturns400() throws Exception {
        mockMvc.perform(get("/api/products?page=0&size=0&sort=name,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedSortPropertyReturns400() throws Exception {
        mockMvc.perform(get("/api/products?page=0&size=20&sort=description,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidSortDirectionReturns400() throws Exception {
        mockMvc.perform(get("/api/products?page=0&size=20&sort=name,sideways"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void validMonetaryValuesAreAcceptedByCreateAndUpdate() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.createProduct(any())).thenReturn(response(id));
        when(productService.updateProduct(eq(id), any())).thenReturn(response(id));

        for (String price : new String[]{"10.50", "99999999999999999.99"}) {
            mockMvc.perform(post("/api/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":%s}
                                    """.formatted(price)))
                    .andExpect(status().isCreated());

            mockMvc.perform(put("/api/products/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":%s}
                                    """.formatted(price)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void invalidMonetaryPrecisionReturns400ForCreateAndUpdate() throws Exception {
        UUID id = UUID.randomUUID();

        for (String price : new String[]{"10.501", "100000000000000000.00", "0", "-10.50"}) {
            mockMvc.perform(post("/api/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":%s}
                                    """.formatted(price)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.validationErrors.price").exists());

            mockMvc.perform(put("/api/products/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":%s}
                                    """.formatted(price)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.validationErrors.price").exists());
        }
    }

    @Test
    void updatingNonexistentProductReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(productService.updateProduct(eq(id), any()))
                .thenThrow(new ProductNotFoundException("Active product not found"));

        mockMvc.perform(put("/api/products/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-1","name":"Keyboard","category":"Accessories","price":99.99}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Active product not found"));
    }

    @Test
    void repeatedDeactivationReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new ProductNotFoundException("Active product not found"))
                .when(productService).deactivateProduct(id);

        mockMvc.perform(delete("/api/products/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Active product not found"));
    }
}