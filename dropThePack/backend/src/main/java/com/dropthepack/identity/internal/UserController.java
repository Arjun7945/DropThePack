package com.dropthepack.identity.internal;

import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
class UserController {

    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    @GetMapping
    UserService.Me me() {
        return users.me(CurrentUser.id());
    }

    @PatchMapping
    UserService.Me update(@Valid @RequestBody UpdateMe req) {
        return users.update(CurrentUser.id(), req.fullName(), req.email(), req.photoMediaId(), req.emergencyContact());
    }

    @PutMapping("/business")
    UserService.BusinessView business(@Valid @RequestBody BusinessRequest req) {
        return users.upsertBusiness(CurrentUser.id(), req.businessName(), req.gstin());
    }

    @GetMapping("/addresses")
    List<UserService.AddressView> addresses() {
        return users.addresses(CurrentUser.id());
    }

    @PostMapping("/addresses")
    UserService.AddressView addAddress(@Valid @RequestBody AddressRequest req) {
        return users.addAddress(CurrentUser.id(), req.label(), req.kind(), req.line(), req.placeLabel(), req.point(),
                req.contactName(), req.contactPhone());
    }

    @DeleteMapping("/addresses/{id}")
    void deleteAddress(@PathVariable UUID id) {
        users.deleteAddress(CurrentUser.id(), id);
    }

    record UpdateMe(@Size(min = 2, max = 120) String fullName, @Email @Size(max = 160) String email,
                    UUID photoMediaId, String emergencyContact) {}

    record BusinessRequest(@NotBlank @Size(max = 160) String businessName,
                           @Pattern(regexp = "^$|^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$", message = "is not a valid GSTIN")
                           String gstin) {}

    record AddressRequest(@NotBlank @Size(max = 40) String label,
                          @NotBlank @Pattern(regexp = "PICKUP|RECEIVER") String kind,
                          @NotBlank @Size(max = 300) String line,
                          @Size(max = 120) String placeLabel,
                          @NotNull @Valid LatLng point,
                          @Size(max = 120) String contactName,
                          String contactPhone) {}
}
