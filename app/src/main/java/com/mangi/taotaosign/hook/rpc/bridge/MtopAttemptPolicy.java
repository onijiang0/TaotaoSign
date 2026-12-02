package com.mangi.taotaosign.hook.rpc.bridge;

/** A lost response does not establish that the server did not process the request. */
final class MtopAttemptPolicy {
    static int maxAttempts(int requested) {
        return 1;
    }
}
