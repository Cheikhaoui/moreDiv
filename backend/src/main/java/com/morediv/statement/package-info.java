/**
 * Reads uploaded broker documents (PDF, image, Excel, CSV, text) into a list of trades with Claude.
 * The model only transcribes what is written; it never calculates. Nothing is saved here: the
 * portfolio feature shows the result for review and saves only what the user confirms.
 */
package com.morediv.statement;
