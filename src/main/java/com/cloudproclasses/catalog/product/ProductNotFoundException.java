package com.cloudproclasses.catalog.product;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Rendered as an RFC 9457 problem response with status 404. */
public class ProductNotFoundException extends ErrorResponseException {

    public ProductNotFoundException(long id) {
        super(HttpStatus.NOT_FOUND,
                ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Product " + id + " not found"),
                null);
    }
}
