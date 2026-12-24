package com.wrights.power;

/** A block entity of Wrights that makes power. Sources that touch pass power along, so a row of them works as one. */
public interface PowerSource {
    PowerBuffer buffer();
}
