package com.project.lovesecret.secret.dto;

/**
 * A Secret as the caller sees it: one record per point of view, so a field the caller may not see is absent from the
 * JSON rather than {@code null} (api-design.md). {@code mine} tells the page which one it got.
 */
public sealed interface SecretResponse permits OwnSecretResponse, SealedSecretResponse, OpenedSecretResponse {

    long id();

    boolean mine();
}
