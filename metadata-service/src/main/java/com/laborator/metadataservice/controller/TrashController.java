package com.laborator.metadataservice.controller;

import com.laborator.metadataservice.dto.TrashResponse;
import com.laborator.metadataservice.service.TrashService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/trash")
public class TrashController {

    private final TrashService trashService;

    public TrashController(TrashService trashService) {
        this.trashService = trashService;
    }

    @GetMapping
    public TrashResponse list(@RequestHeader("X-User-Id") UUID userId) {
        return trashService.list(userId);
    }
}
