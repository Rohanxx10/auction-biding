package com.example.auction.domain;

/** OPEN -> CLOSED (waiting for the winner to pay, saga running) -> SOLD | UNSOLD.  A seller may CANCEL while there are no bids. */
public enum AuctionStatus { OPEN, CLOSED, SOLD, UNSOLD, CANCELLED }
