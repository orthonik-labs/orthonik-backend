package com.orthonik.backend.modules.wallet.service;

import com.orthonik.backend.modules.wallet.dto.FundsDirection;
import com.orthonik.backend.modules.wallet.dto.FundsMovement;
import com.orthonik.backend.modules.wallet.dto.MoveFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferFundsCommand;
import com.orthonik.backend.modules.wallet.dto.TransferMovement;
import com.orthonik.backend.modules.wallet.entity.Wallet;
import com.orthonik.backend.modules.wallet.entity.WalletCurrency;
import com.orthonik.backend.modules.wallet.entity.WalletStatus;
import com.orthonik.backend.modules.wallet.entity.WalletType;
import com.orthonik.backend.modules.wallet.exception.CurrencyMismatchException;
import com.orthonik.backend.modules.wallet.exception.InsufficientFundsException;
import com.orthonik.backend.modules.wallet.exception.SameWalletTransferException;
import com.orthonik.backend.modules.wallet.exception.WalletNotActiveException;
import com.orthonik.backend.modules.wallet.exception.WalletNotFoundException;
import com.orthonik.backend.modules.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletMovementServiceTest {

    private static final UUID SYSTEM_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SENDER_WALLET_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID RECIPIENT_WALLET_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID SENDER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID RECIPIENT_ID = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    @Mock
    private WalletRepository walletRepository;
    @InjectMocks
    private WalletMovementService service;

    @Test
    void topUpCreditsUserAndDebitsSystem() {
        Wallet user = userWallet(SENDER_WALLET_ID, SENDER_ID, "0", WalletStatus.ACTIVE);
        Wallet system = systemWallet("0");
        stubExternal(user, system);

        FundsMovement movement = service.move(command("100", FundsDirection.IN));

        assertThat(user.getBalance()).isEqualByComparingTo("100");
        assertThat(system.getBalance()).isEqualByComparingTo("-100");
        assertThat(movement.debitWalletId()).isEqualTo(SYSTEM_ID);
        assertThat(movement.creditWalletId()).isEqualTo(SENDER_WALLET_ID);
    }

    @Test
    void topUpIsAllowedForFrozenWallet() {
        Wallet user = userWallet(SENDER_WALLET_ID, SENDER_ID, "0", WalletStatus.FROZEN);
        stubExternal(user, systemWallet("0"));

        service.move(command("100", FundsDirection.IN));

        assertThat(user.getBalance()).isEqualByComparingTo("100");
    }

    @Test
    void topUpIsRejectedForClosedWallet() {
        stubExternal(userWallet(SENDER_WALLET_ID, SENDER_ID, "0", WalletStatus.CLOSED), systemWallet("0"));

        assertThatThrownBy(() -> service.move(command("100", FundsDirection.IN)))
                .isInstanceOf(WalletNotActiveException.class);
    }

    @Test
    void withdrawalIsRejectedForFrozenWallet() {
        stubExternal(userWallet(SENDER_WALLET_ID, SENDER_ID, "500", WalletStatus.FROZEN), systemWallet("0"));

        assertThatThrownBy(() -> service.move(command("100", FundsDirection.OUT)))
                .isInstanceOf(WalletNotActiveException.class);
    }

    @Test
    void withdrawalIsRejectedWhenBalanceIsTooLow() {
        Wallet user = userWallet(SENDER_WALLET_ID, SENDER_ID, "99.9999", WalletStatus.ACTIVE);
        stubExternal(user, systemWallet("0"));

        assertThatThrownBy(() -> service.move(command("100", FundsDirection.OUT)))
                .isInstanceOf(InsufficientFundsException.class);
        assertThat(user.getBalance()).isEqualByComparingTo("99.9999");
    }

    @Test
    void withdrawalOfWholeBalanceIsAllowed() {
        Wallet user = userWallet(SENDER_WALLET_ID, SENDER_ID, "100", WalletStatus.ACTIVE);
        stubExternal(user, systemWallet("0"));

        service.move(command("100", FundsDirection.OUT));

        assertThat(user.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void anotherUsersWalletIsNotFoundAndNothingIsLocked() {
        when(walletRepository.findCurrencyByIdAndUserId(SENDER_WALLET_ID, SENDER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.move(command("100", FundsDirection.OUT)))
                .isInstanceOf(WalletNotFoundException.class);
        verify(walletRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void transferMovesMoneyAndReturnsRecipient() {
        Wallet source = userWallet(SENDER_WALLET_ID, SENDER_ID, "500", WalletStatus.ACTIVE);
        Wallet destination = userWallet(RECIPIENT_WALLET_ID, RECIPIENT_ID, "10", WalletStatus.ACTIVE);
        stubTransfer(source, destination);

        TransferMovement result = service.transfer(transferCommand("100"));

        assertThat(source.getBalance()).isEqualByComparingTo("400");
        assertThat(destination.getBalance()).isEqualByComparingTo("110");
        assertThat(result.recipientUserId()).isEqualTo(RECIPIENT_ID);
    }

    @Test
    void transferLocksLowerIdFirstEvenWhenSenderHasHigherId() {
        Wallet higher = userWallet(RECIPIENT_WALLET_ID, SENDER_ID, "500", WalletStatus.ACTIVE);
        Wallet lower = userWallet(SENDER_WALLET_ID, RECIPIENT_ID, "0", WalletStatus.ACTIVE);
        stubTransfer(higher, lower);

        service.transfer(new TransferFundsCommand(
                SENDER_ID, RECIPIENT_WALLET_ID, SENDER_WALLET_ID, new BigDecimal("100")));

        InOrder order = inOrder(walletRepository);
        order.verify(walletRepository).findByIdForUpdate(SENDER_WALLET_ID);
        order.verify(walletRepository).findByIdForUpdate(RECIPIENT_WALLET_ID);
    }

    @Test
    void transferToSameWalletIsRejected() {
        assertThatThrownBy(() -> service.transfer(new TransferFundsCommand(
                SENDER_ID, SENDER_WALLET_ID, SENDER_WALLET_ID, new BigDecimal("1"))))
                .isInstanceOf(SameWalletTransferException.class);
    }

    @Test
    void transferBetweenCurrenciesIsRejected() {
        when(walletRepository.findCurrencyByIdAndUserId(SENDER_WALLET_ID, SENDER_ID))
                .thenReturn(Optional.of(WalletCurrency.BDT));
        when(walletRepository.findCurrencyByIdAndType(RECIPIENT_WALLET_ID, WalletType.USER))
                .thenReturn(Optional.of(WalletCurrency.USD));

        assertThatThrownBy(() -> service.transfer(transferCommand("1")))
                .isInstanceOf(CurrencyMismatchException.class);
        verify(walletRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void transferToFrozenWalletIsAllowed() {
        Wallet destination = userWallet(RECIPIENT_WALLET_ID, RECIPIENT_ID, "0", WalletStatus.FROZEN);
        stubTransfer(userWallet(SENDER_WALLET_ID, SENDER_ID, "500", WalletStatus.ACTIVE), destination);

        service.transfer(transferCommand("100"));

        assertThat(destination.getBalance()).isEqualByComparingTo("100");
    }

    @Test
    void transferToClosedWalletIsRejected() {
        stubTransfer(userWallet(SENDER_WALLET_ID, SENDER_ID, "500", WalletStatus.ACTIVE),
                userWallet(RECIPIENT_WALLET_ID, RECIPIENT_ID, "0", WalletStatus.CLOSED));

        assertThatThrownBy(() -> service.transfer(transferCommand("100")))
                .isInstanceOf(WalletNotActiveException.class);
    }

    private MoveFundsCommand command(String amount, FundsDirection direction) {
        return new MoveFundsCommand(SENDER_WALLET_ID, SENDER_ID, new BigDecimal(amount), direction);
    }

    private TransferFundsCommand transferCommand(String amount) {
        return new TransferFundsCommand(SENDER_ID, SENDER_WALLET_ID, RECIPIENT_WALLET_ID, new BigDecimal(amount));
    }

    private void stubExternal(Wallet user, Wallet system) {
        when(walletRepository.findCurrencyByIdAndUserId(user.getId(), SENDER_ID))
                .thenReturn(Optional.of(WalletCurrency.BDT));
        when(walletRepository.findIdByTypeAndCurrency(WalletType.SYSTEM, WalletCurrency.BDT))
                .thenReturn(Optional.of(SYSTEM_ID));
        when(walletRepository.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        when(walletRepository.findByIdForUpdate(SYSTEM_ID)).thenReturn(Optional.of(system));
    }

    private void stubTransfer(Wallet source, Wallet destination) {
        when(walletRepository.findCurrencyByIdAndUserId(source.getId(), SENDER_ID))
                .thenReturn(Optional.of(WalletCurrency.BDT));
        when(walletRepository.findCurrencyByIdAndType(destination.getId(), WalletType.USER))
                .thenReturn(Optional.of(WalletCurrency.BDT));
        when(walletRepository.findByIdForUpdate(source.getId())).thenReturn(Optional.of(source));
        when(walletRepository.findByIdForUpdate(destination.getId())).thenReturn(Optional.of(destination));
    }

    private Wallet userWallet(UUID id, UUID userId, String balance, WalletStatus status) {
        return Wallet.builder().id(id).userId(userId).balance(new BigDecimal(balance)).status(status).build();
    }

    private Wallet systemWallet(String balance) {
        return Wallet.builder().id(SYSTEM_ID).type(WalletType.SYSTEM)
                .balance(new BigDecimal(balance)).status(WalletStatus.ACTIVE).build();
    }
}