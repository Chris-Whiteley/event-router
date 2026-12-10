package io.github.chriswhiteley.eventrouter;

public interface  RemoteHandler extends Handler {
    String getRemoteService();
    String getRemoteServicesDomain();

    /**
     * @param domainA - domain name
     * @param domainB - domain name
     * @return true if domainA and domainB are in the same branch false otherwise
     */
    static boolean domainsInSameBranch(String domainA, String domainB) {
        return Domain.stringsInSameBranch(domainA, domainB);
    }
}
