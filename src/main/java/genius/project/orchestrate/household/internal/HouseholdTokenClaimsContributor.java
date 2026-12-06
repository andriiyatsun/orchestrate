package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.internal.repository.MembershipRepository;

import genius.project.orchestrate.identity.TokenClaimsContributor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
class HouseholdTokenClaimsContributor implements TokenClaimsContributor {

    private final MembershipRepository membershipRepository;

    HouseholdTokenClaimsContributor(MembershipRepository membershipRepository) {
        this.membershipRepository = membershipRepository;
    }

    @Override
    public Map<String, Object> claimsFor(UUID userId) {
        Map<String, List<String>> households = membershipRepository.findByUserId(userId).stream()
                .collect(Collectors.toMap(
                        membership -> membership.householdId().toString(),
                        membership -> membership.permissions().stream()
                                .map(Enum::name)
                                .toList()
                ));

        return Map.of("households", households);
    }
}