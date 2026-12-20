package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
)

const (
	protoAbridged           uint32 = 0xefefefef
	protoIntermediate       uint32 = 0xeeeeeeee
	protoPaddedIntermediate uint32 = 0xdddddddd
)

type obfuscatedHeader struct {
	ProtoTag uint32
	DCID     int
	Dec      cipher.Stream
	Enc      cipher.Stream
}

func isValidProtoTag(tag uint32) bool {
	return tag == protoAbridged || tag == protoIntermediate || tag == protoPaddedIntermediate
}

func reverseBytes(src []byte) []byte {
	out := make([]byte, len(src))
	for i := range src {
		out[i] = src[len(src)-1-i]
	}
	return out
}

func newCTRStream(key []byte, iv []byte) (cipher.Stream, error) {
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	return cipher.NewCTR(block, iv), nil
}

// deriveObfuscatedKey returns the AES-256 key for obfuscated2:
//   - Direct MTProto (no proxy secret): raw 32-byte slice from the init header.
//   - MTProxy (non-empty proxy secret): SHA256(key32 || secret).
func deriveObfuscatedKey(key32 []byte, secret []byte) []byte {
	if len(secret) == 0 {
		return key32
	}
	h := sha256.New()
	h.Write(key32)
	h.Write(secret)
	return h.Sum(nil)
}

func parseClientObfuscatedHeader(r io.Reader, secret []byte) (*obfuscatedHeader, error) {
	var wire [64]byte
	if _, err := io.ReadFull(r, wire[:]); err != nil {
		return nil, err
	}

	decKey := deriveObfuscatedKey(wire[8:40], secret)
	decIV := wire[40:56]
	decStream, err := newCTRStream(decKey, decIV)
	if err != nil {
		return nil, err
	}

	var plain [64]byte
	decStream.XORKeyStream(plain[:], wire[:])

	protoTag := binary.LittleEndian.Uint32(plain[56:60])
	if !isValidProtoTag(protoTag) {
		return nil, fmt.Errorf("unsupported obfuscated2 protocol tag: 0x%08x", protoTag)
	}
	dcID := int(int16(binary.LittleEndian.Uint16(plain[60:62])))

	rev := reverseBytes(wire[8:56])
	encKey := deriveObfuscatedKey(rev[0:32], secret)
	encIV := rev[32:48]
	encStream, err := newCTRStream(encKey, encIV)
	if err != nil {
		return nil, err
	}

	return &obfuscatedHeader{
		ProtoTag: protoTag,
		DCID:     dcID,
		Dec:      decStream,
		Enc:      encStream,
	}, nil
}

func isReservedInitPrefix(init []byte) bool {
	if init[0] == 0xef {
		return true
	}
	first4 := binary.LittleEndian.Uint32(init[0:4])
	switch first4 {
	case 0x44414548, // HEAD
		0x54534f50, // POST
		0x20544547, // GET
		0x4954504f, // OPTI
		0xeeeeeeee,
		0xdddddddd,
		0x02010316:
		return true
	}
	if binary.LittleEndian.Uint32(init[4:8]) == 0 {
		return true
	}
	return false
}

// buildUpstreamObfuscatedHeader builds a fresh direct obfuscated2 header
// (no proxy secret, raw 32-byte keys) for connecting to Telegram DC / apiws.
func buildUpstreamObfuscatedHeader(protoTag uint32, dcID int) ([64]byte, cipher.Stream, cipher.Stream, error) {
	var init [64]byte
	var wire [64]byte
	if !isValidProtoTag(protoTag) {
		return wire, nil, nil, errors.New("invalid protocol tag")
	}

	for {
		if _, err := rand.Read(init[:]); err != nil {
			return wire, nil, nil, err
		}
		if !isReservedInitPrefix(init[:]) {
			break
		}
	}

	binary.LittleEndian.PutUint32(init[56:60], protoTag)
	binary.LittleEndian.PutUint16(init[60:62], uint16(int16(dcID)))

	encKey := deriveObfuscatedKey(init[8:40], nil)
	encIV := init[40:56]
	encStream, err := newCTRStream(encKey, encIV)
	if err != nil {
		return wire, nil, nil, err
	}

	rev := reverseBytes(init[8:56])
	decKey := deriveObfuscatedKey(rev[0:32], nil)
	decIV := rev[32:48]
	decStream, err := newCTRStream(decKey, decIV)
	if err != nil {
		return wire, nil, nil, err
	}

	encStream.XORKeyStream(wire[:], init[:])
	copy(wire[0:56], init[0:56])
	return wire, encStream, decStream, nil
}
