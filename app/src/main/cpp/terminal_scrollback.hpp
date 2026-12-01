#ifndef TERMINAL_SCROLLBACK_HPP
#define TERMINAL_SCROLLBACK_HPP

#include <algorithm>
#include <cstddef>
#include <deque>
#include <utility>
#include <vector>

#include <vterm.h>

class TerminalScrollback {
public:
    explicit TerminalScrollback(std::size_t capacity = 2000) : capacity_(capacity) {}

    bool push(int columns, const VTermScreenCell* cells) {
        if (columns < 0 || (columns > 0 && cells == nullptr) || capacity_ == 0)
            return false;
        std::vector<VTermScreenCell> row;
        if (columns > 0)
            row.assign(cells, cells + columns);
        if (rows_.size() == capacity_)
            rows_.pop_front();
        rows_.push_back(std::move(row));
        return true;
    }

    bool pop(int columns, VTermScreenCell* destination) {
        if (rows_.empty() || columns < 0 || (columns > 0 && destination == nullptr))
            return false;
        const auto& row = rows_.back();
        for (int column = 0; column < columns; ++column) {
            VTermScreenCell cell{};
            cell.width = 1;
            cell.chars[0] = ' ';
            if (static_cast<std::size_t>(column) < row.size())
                cell = row[static_cast<std::size_t>(column)];
            destination[column] = cell;
        }
        rows_.pop_back();
        return true;
    }

    void clear() noexcept { rows_.clear(); }
    std::size_t size() const noexcept { return rows_.size(); }
    std::size_t capacity() const noexcept { return capacity_; }

    const std::vector<VTermScreenCell>* at(std::size_t index) const noexcept {
        if (index >= rows_.size())
            return nullptr;
        return &rows_[index];
    }

private:
    std::size_t capacity_;
    std::deque<std::vector<VTermScreenCell>> rows_;
};

#endif
