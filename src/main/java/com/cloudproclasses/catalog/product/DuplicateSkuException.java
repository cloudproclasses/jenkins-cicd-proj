package com.cloudproclasses.catalog.product;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Rendered as an RFC 9457 problem response with status 409. */
public class DuplicateSkuException extends ErrorResponseException {

    public DuplicateSkuException(String sku) {
        super(HttpStatus.CONFLICT,
                ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "SKU " + sku + " already exists"),
                null);
    }
}
