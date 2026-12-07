package com.orthonik.backend.modules.transaction.service;

import com.orthonik.backend.modules.transaction.dto.StatementFormat;
import com.orthonik.backend.modules.transaction.dto.StatementLine;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.user.dto.UserSummary;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Iterator;

/** Writes a statement in one file format. Add a new format by adding a new implementation. */
public interface StatementWriter {

    StatementFormat format();

    void write(StatementSummary summary, UserSummary holder, Iterator<StatementLine> lines,
               OutputStream out) throws IOException;
}