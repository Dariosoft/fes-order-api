package com.friendlyeshop.order.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

class ApiExceptionHandlerWebTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void mapsUnauthorizedSessionTo401() throws Exception {
        mockMvc.perform(get("/test/unauthorized"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
    }

    @Test
    void mapsForbiddenAccessTo403() throws Exception {
        mockMvc.perform(get("/test/forbidden"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("forbidden"));
    }

    @Test
    void mapsOrderNotFoundTo404() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("order_not_found"));
    }

    @Test
    void mapsOrderConflictTo409() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("order_conflict"));
    }

    @Test
    void mapsOptimisticLockTo409() throws Exception {
        mockMvc.perform(get("/test/lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("order_conflict"));
    }

    @Test
    void mapsInvalidOrderTo400() throws Exception {
        mockMvc.perform(get("/test/invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_order"));
    }

    @Test
    void mapsTypeMismatchTo400() throws Exception {
        mockMvc.perform(get("/test/mismatch"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @RestController
    static class ThrowingController {

        @GetMapping("/test/unauthorized")
        void unauthorized() {
            throw new UnauthorizedSessionException("no session");
        }

        @GetMapping("/test/forbidden")
        void forbidden() {
            throw new ForbiddenOrderAccessException("forbidden");
        }

        @GetMapping("/test/not-found")
        void notFound() {
            throw new OrderNotFoundException("missing");
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new OrderConflictException("bad state");
        }

        @GetMapping("/test/lock")
        void lock() {
            throw new OptimisticLockingFailureException("concurrent");
        }

        @GetMapping("/test/invalid")
        void invalid() {
            throw new InvalidOrderException("invalid");
        }

        @GetMapping("/test/mismatch")
        void mismatch() {
            throw new MethodArgumentTypeMismatchException(
                    "abc", Integer.class, "page", null, new NumberFormatException());
        }
    }
}
