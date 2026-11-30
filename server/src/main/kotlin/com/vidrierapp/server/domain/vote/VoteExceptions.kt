package com.vidrierapp.server.domain.vote

class DuplicateVoteException : RuntimeException("A vote was already submitted for this shop")
class RateLimitExceededException :
    RuntimeException("Too many votes from this network; try again later")
