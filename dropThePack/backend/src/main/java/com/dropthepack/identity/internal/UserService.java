package com.dropthepack.identity.internal;

import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.identity.UserSummary;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.PhoneNumbers;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserService implements IdentityFacade {

    private final AppUserRepository users;
    private final AddressRepository addresses;
    private final BusinessProfileRepository businesses;
    private final FieldCipher cipher;
    private final MediaFacade media;

    UserService(AppUserRepository users, AddressRepository addresses, BusinessProfileRepository businesses,
                FieldCipher cipher, MediaFacade media) {
        this.users = users;
        this.addresses = addresses;
        this.businesses = businesses;
        this.cipher = cipher;
        this.media = media;
    }

    // ---------------------------------------------------------------- facade

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> find(UUID userId) {
        return users.findById(userId).map(UserService::summary);
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummary get(UUID userId) {
        return find(userId).orElseThrow(() -> ApiException.notFound("User"));
    }

    @Override
    @Transactional(readOnly = true)
    public String phone(UUID userId) {
        return cipher.decrypt(user(userId).getPhoneEnc());
    }

    @Override
    @Transactional
    public void grantRole(UUID userId, String role) {
        user(userId).getRoles().add(role);
    }

    @Override
    @Transactional
    public void revokeRole(UUID userId, String role) {
        user(userId).getRoles().remove(role);
    }

    // ---------------------------------------------------------------- profile

    @Transactional(readOnly = true)
    Me me(UUID userId) {
        AppUser u = user(userId);
        String photoUrl = u.getPhotoMediaId() == null ? null : media.downloadUrl(u.getPhotoMediaId());
        BusinessView business = businesses.findById(userId)
                .map(b -> new BusinessView(b.getBusinessName(), b.getGstin(), b.getVerificationStatus())).orElse(null);
        return new Me(u.getId(), cipher.decrypt(u.getPhoneEnc()), u.getFullName(), u.getEmail(), photoUrl,
                u.getKycStatus().name(), Set.copyOf(u.getRoles()),
                u.getEmergencyContactEnc() == null ? null : cipher.decrypt(u.getEmergencyContactEnc()), business);
    }

    @Transactional
    Me update(UUID userId, String fullName, String email, UUID photoMediaId, String emergencyContact) {
        AppUser u = user(userId);
        if (fullName != null && !fullName.isBlank()) {
            if (u.getKycStatus() == AppUser.KycStatus.VERIFIED && !fullName.trim().equals(u.getFullName())) {
                throw ApiException.invalidState("Your name is locked after identity verification. Contact support to change it.");
            }
            u.setFullName(fullName.trim());
        }
        if (email != null) {
            u.setEmail(email.isBlank() ? null : email.trim());
        }
        if (photoMediaId != null) {
            media.requireUploaded(photoMediaId, userId, MediaPurpose.PROFILE);
            u.setPhotoMediaId(photoMediaId);
        }
        if (emergencyContact != null) {
            u.setEmergencyContactEnc(emergencyContact.isBlank() ? null : cipher.encrypt(PhoneNumbers.normalize(emergencyContact)));
        }
        return me(userId);
    }

    @Transactional
    BusinessView upsertBusiness(UUID userId, String name, String gstin) {
        BusinessProfile b = businesses.findById(userId).orElseGet(() -> new BusinessProfile(userId));
        b.update(name.trim(), gstin == null || gstin.isBlank() ? null : gstin.trim().toUpperCase());
        businesses.save(b);
        return new BusinessView(b.getBusinessName(), b.getGstin(), b.getVerificationStatus());
    }

    // ---------------------------------------------------------------- addresses

    @Transactional(readOnly = true)
    List<AddressView> addresses(UUID userId) {
        return addresses.findByUserIdOrderByCreatedAtDesc(userId).stream().map(this::view).toList();
    }

    @Transactional
    AddressView addAddress(UUID userId, String label, String kind, String line, String placeLabel, LatLng point,
                           String contactName, String contactPhone) {
        Address a = addresses.save(new Address(userId, label, kind, cipher.encrypt(line), placeLabel, Geo.point(point),
                contactName, contactPhone == null || contactPhone.isBlank() ? null
                : cipher.encrypt(PhoneNumbers.normalize(contactPhone))));
        return view(a);
    }

    @Transactional
    void deleteAddress(UUID userId, UUID addressId) {
        Address a = addresses.findById(addressId).orElseThrow(() -> ApiException.notFound("Address"));
        if (!a.getUserId().equals(userId)) {
            throw ApiException.notFound("Address");
        }
        addresses.delete(a);
    }

    private AddressView view(Address a) {
        return new AddressView(a.getId(), a.getLabel(), a.getKind(), cipher.decrypt(a.getLineEnc()), a.getPlaceLabel(),
                Geo.latLng(a.getPoint()), a.getContactName(),
                a.getContactPhoneEnc() == null ? null : cipher.decrypt(a.getContactPhoneEnc()));
    }

    private AppUser user(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    private static UserSummary summary(AppUser u) {
        return new UserSummary(u.getId(), u.getFullName(), u.getPhotoMediaId(), u.getKycStatus().name(), Set.copyOf(u.getRoles()));
    }

    record Me(UUID id, String phone, String fullName, String email, String photoUrl, String kycStatus,
              Set<String> roles, String emergencyContact, BusinessView business) {}

    record BusinessView(String businessName, String gstin, String verificationStatus) {}

    record AddressView(UUID id, String label, String kind, String line, String placeLabel, LatLng point,
                       String contactName, String contactPhone) {}
}
