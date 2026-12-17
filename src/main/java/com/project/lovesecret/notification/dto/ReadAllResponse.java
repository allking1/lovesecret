package com.project.lovesecret.notification.dto;

/** How many notifications "read all" changed (BR-NT-5); 0 when everything up to {@code upToId} was already read. */
public record ReadAllResponse(int marked) {}
